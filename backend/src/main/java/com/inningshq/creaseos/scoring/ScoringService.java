package com.inningshq.creaseos.scoring;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.player.PlayerRepository;
import com.inningshq.creaseos.scoring.ScoringDtos.BatchRequest;
import com.inningshq.creaseos.scoring.ScoringDtos.BatchResult;
import com.inningshq.creaseos.scoring.ScoringDtos.EventInput;
import com.inningshq.creaseos.scoring.ScoringDtos.TossRequest;
import com.inningshq.creaseos.scoring.ScoringRepositories.BallEventRepository;
import com.inningshq.creaseos.scoring.ScoringRepositories.OutboxRepository;
import com.inningshq.creaseos.scoring.ScoringRepositories.ScorecardRepository;
import com.inningshq.creaseos.security.OrgScopeEvaluator;
import com.inningshq.creaseos.tournament.CricketMatch;
import com.inningshq.creaseos.tournament.MatchStatus;
import com.inningshq.creaseos.tournament.Tournament;
import com.inningshq.creaseos.tournament.TournamentRepositories.MatchRepository;
import com.inningshq.creaseos.tournament.TournamentRepositories.SquadRepository;
import com.inningshq.creaseos.tournament.TournamentRepositories.TeamRepository;
import com.inningshq.creaseos.tournament.TournamentRepositories.TournamentRepository;
import com.inningshq.creaseos.tournament.TournamentStatus;
import com.inningshq.creaseos.tournament.TournamentTeam;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.annotation.Transactional;

/**
 * Write path of live scoring. A batch is applied atomically under the match row lock: duplicates are skipped by
 * client_event_uuid, the server assigns seq_no, the scorecard projection is rebuilt in the same transaction, and
 * the outbox row commits with it. Cache and fan-out run only after the commit, and never affect its outcome.
 */
@Service
public class ScoringService {

	private static final Set<WicketType> WIDE_OK = EnumSet.of(WicketType.STUMPED, WicketType.RUN_OUT,
			WicketType.HIT_WICKET, WicketType.OBSTRUCTING_FIELD);
	private static final Set<WicketType> NO_BALL_OK = EnumSet.of(WicketType.RUN_OUT, WicketType.OBSTRUCTING_FIELD,
			WicketType.HIT_BALL_TWICE);

	private final MatchRepository matches;
	private final TournamentRepository tournaments;
	private final TeamRepository teams;
	private final SquadRepository squads;
	private final BallEventRepository events;
	private final ScorecardRepository scorecards;
	private final OutboxRepository outbox;
	private final PlayerRepository players;
	private final OrgScopeEvaluator scope;
	private final LiveCache cache;
	private final SseHub hub;

	public ScoringService(MatchRepository matches, TournamentRepository tournaments, TeamRepository teams,
			SquadRepository squads, BallEventRepository events, ScorecardRepository scorecards,
			OutboxRepository outbox, PlayerRepository players, OrgScopeEvaluator scope, LiveCache cache, SseHub hub) {
		this.matches = matches;
		this.tournaments = tournaments;
		this.teams = teams;
		this.squads = squads;
		this.events = events;
		this.scorecards = scorecards;
		this.outbox = outbox;
		this.players = players;
		this.scope = scope;
		this.cache = cache;
		this.hub = hub;
	}

	@Transactional
	public void recordToss(UUID matchId, TossRequest req, UUID callerId) {
		CricketMatch m = matches.lockById(matchId).orElseThrow(() -> notFound("Match"));
		Tournament t = tournament(m);
		authorize(callerId, m, t);
		if (m.getStatus() != MatchStatus.SCHEDULED || events.maxSeq(matchId) > 0) {
			throw conflict("MATCH_STARTED", "The toss can only be recorded before the first ball");
		}
		if (!req.winnerTeamId().equals(m.getHomeTeamId()) && !req.winnerTeamId().equals(m.getAwayTeamId())) {
			throw unprocessable("TOSS_TEAM", "The toss winner must be one of the two teams");
		}
		m.setTossWinnerTeamId(req.winnerTeamId());
		m.setTossDecision(req.decision());
		matches.save(m);
	}

	@Transactional
	public BatchResult ingest(UUID matchId, BatchRequest req, UUID callerId) {
		CricketMatch m = matches.lockById(matchId).orElseThrow(() -> notFound("Match"));
		Tournament t = tournament(m);
		authorize(callerId, m, t);
		if (m.getStatus() == MatchStatus.ABANDONED || m.getStatus() == MatchStatus.LOCKED) {
			throw conflict("MATCH_CLOSED", "This match no longer accepts scoring events");
		}
		if (t.getStatus() == TournamentStatus.DRAFT || t.getStatus() == TournamentStatus.ARCHIVED) {
			throw conflict("TOURNAMENT_NOT_LIVE", "The tournament is not open for scoring");
		}
		if (m.getTossWinnerTeamId() == null) {
			throw conflict("TOSS_REQUIRED", "Record the toss before scoring");
		}

		Set<UUID> homeSquad = squadOf(m.getHomeTeamId());
		Set<UUID> awaySquad = squadOf(m.getAwayTeamId());
		List<UUID> incomingIds = req.events().stream().map(EventInput::clientEventUuid).toList();
		Set<UUID> known = new HashSet<>(events.existingClientIds(matchId, incomingIds));
		Set<UUID> undone = new HashSet<>(events.undoneTargets(matchId));
		Map<UUID, BallEventType> typeById = new HashMap<>();
		Set<UUID> undoTargets = req.events().stream().map(EventInput::targetEventUuid)
				.filter(java.util.Objects::nonNull).collect(Collectors.toSet());
		if (!undoTargets.isEmpty()) {
			events.findByClientIds(matchId, undoTargets).forEach(b -> typeById.put(b.getClientEventUuid(), b.getEventType()));
		}

		int seq = events.maxSeq(matchId);
		int accepted = 0;
		int duplicates = 0;
		List<BallEvent> toSave = new ArrayList<>();
		for (int i = 0; i < req.events().size(); i++) {
			EventInput in = req.events().get(i);
			if (known.contains(in.clientEventUuid())) {
				duplicates++;
				continue;
			}
			BallEvent e = validateAndBuild(i, in, m, homeSquad, awaySquad, typeById, undone);
			e.setMatchId(matchId);
			e.setSeqNo(++seq);
			toSave.add(e);
			known.add(in.clientEventUuid());
			typeById.put(in.clientEventUuid(), in.type());
			accepted++;
		}
		events.saveAll(toSave);
		events.flush();

		Scorecard card = rebuild(m, t);
		if (accepted > 0) {
			OutboxEvent o = new OutboxEvent();
			o.setAggregateType("MATCH");
			o.setAggregateId(matchId);
			o.setEventType("SCORECARD_UPDATED");
			o.setPayload("{\"matchId\":\"" + matchId + "\",\"lastSeqNo\":" + card.lastSeqNo() + "}");
			outbox.save(o);
			String json = ScorecardJson.write(card);
			afterCommit(() -> {
				cache.put(matchId, json);
				if (!cache.publish(matchId, json)) {
					hub.broadcast(matchId, json);
				}
			});
		}
		return new BatchResult(accepted, duplicates, card.lastSeqNo(), card.live(), card.warnings());
	}

	/** Read side for fans: cache, then the stored projection, then an empty card. Never touches the event table. */
	@Transactional(readOnly = true)
	public String publicScorecardJson(UUID matchId) {
		CricketMatch m = matches.findById(matchId).orElseThrow(() -> notFound("Match"));
		Tournament t = tournament(m);
		if (t.getStatus() == TournamentStatus.DRAFT) {
			throw notFound("Match");
		}
		return cache.get(matchId).orElseGet(() -> {
			String json = scorecards.findById(matchId).map(MatchScorecard::getScorecardJson)
					.orElseGet(() -> ScorecardJson.write(project(m, t, List.of())));
			cache.put(matchId, json);
			return json;
		});
	}

	// ---- internals -----------------------------------------------------------------------------------------------

	private Scorecard rebuild(CricketMatch m, Tournament t) {
		List<BallEvent> all = events.findByMatchIdOrderBySeqNoAsc(m.getId());
		Scorecard card = project(m, t, all);
		String json = ScorecardJson.write(card);
		MatchScorecard row = scorecards.findById(m.getId()).orElseGet(() -> {
			MatchScorecard s = new MatchScorecard();
			s.setMatchId(m.getId());
			return s;
		});
		row.setLastSeqNo(card.lastSeqNo());
		row.setScorecardJson(json);
		row.setUpdatedAt(Instant.now());
		scorecards.save(row);
		if (card.status() != m.getStatus()) {
			m.setStatus(card.status());
			matches.save(m);
		}
		return card;
	}

	private Scorecard project(CricketMatch m, Tournament t, List<BallEvent> all) {
		Set<UUID> ids = new HashSet<>();
		for (BallEvent b : all) {
			for (UUID id : new UUID[] {b.getStrikerId(), b.getNonStrikerId(), b.getBowlerId(), b.getDismissedPlayerId(),
					b.getFielderId()}) {
				if (id != null) {
					ids.add(id);
				}
			}
		}
		Map<UUID, String> names = ids.isEmpty() ? Map.of() : players.namesOf(ids).stream()
				.collect(Collectors.toMap(PlayerRepository.NameRow::getId, PlayerRepository.NameRow::getName));
		Map<UUID, String> teamNames = teams.findAllById(List.of(m.getHomeTeamId(), m.getAwayTeamId())).stream()
				.collect(Collectors.toMap(TournamentTeam::getId, TournamentTeam::getTeamName));
		var rules = t.squadRules();
		return ScorecardProjector.project(new ScorecardProjector.Context(m.getId(), m.getStatus(), t.getFormat(),
				t.getOversPerInnings(), rules.playersPerSide(), rules.maxOversPerBowler(), teamNames, names), all);
	}

	private BallEvent validateAndBuild(int idx, EventInput in, CricketMatch m, Set<UUID> homeSquad, Set<UUID> awaySquad,
			Map<UUID, BallEventType> typeById, Set<UUID> undone) {
		BallEventType type = in.type();
		BallEvent e = new BallEvent();
		e.setClientEventUuid(in.clientEventUuid());
		e.setEventType(type);
		e.setInningsNo(in.inningsNo().shortValue());
		e.setOverNo(in.overNo());
		e.setBallNo(in.ballNo());
		e.setRecordedAtClient(in.recordedAtClient());
		switch (type) {
			case UNDO -> {
				UUID target = in.targetEventUuid();
				if (target == null) {
					throw bad(idx, "UNDO needs targetEventUuid");
				}
				BallEventType targetType = typeById.get(target);
				if (targetType == null) {
					throw bad(idx, "UNDO target does not exist in this match");
				}
				if (targetType == BallEventType.UNDO) {
					throw bad(idx, "An UNDO cannot be undone; score the ball again instead");
				}
				if (!undone.add(target)) {
					throw bad(idx, "That event is already undone");
				}
				e.setTargetEventUuid(target);
			}
			case INNINGS_END, MATCH_END -> {
			}
			case PENALTY -> {
				requireTeam(idx, in.battingTeamId(), m);
				if (in.extraRuns() < 1) {
					throw bad(idx, "PENALTY needs extraRuns of at least 1");
				}
				e.setBattingTeamId(in.battingTeamId());
				e.setExtraType(ExtraType.PENALTY);
				e.setExtraRuns(in.extraRuns().shortValue());
			}
			case DELIVERY -> buildDelivery(idx, in, m, homeSquad, awaySquad, e);
		}
		if (type != BallEventType.UNDO && in.targetEventUuid() != null) {
			throw bad(idx, "targetEventUuid is only for UNDO");
		}
		return e;
	}

	private void buildDelivery(int idx, EventInput in, CricketMatch m, Set<UUID> homeSquad, Set<UUID> awaySquad,
			BallEvent e) {
		requireTeam(idx, in.battingTeamId(), m);
		if (in.strikerId() == null || in.nonStrikerId() == null || in.bowlerId() == null) {
			throw bad(idx, "A delivery needs strikerId, nonStrikerId and bowlerId");
		}
		boolean homeBats = in.battingTeamId().equals(m.getHomeTeamId());
		Set<UUID> bat = homeBats ? homeSquad : awaySquad;
		Set<UUID> field = homeBats ? awaySquad : homeSquad;
		if (in.strikerId().equals(in.nonStrikerId())) {
			throw bad(idx, "Striker and non-striker must differ");
		}
		if (!bat.contains(in.strikerId()) || !bat.contains(in.nonStrikerId())) {
			throw bad(idx, "Batters must be in the batting team's squad");
		}
		if (!field.contains(in.bowlerId())) {
			throw bad(idx, "The bowler must be in the fielding team's squad");
		}
		ExtraType x = in.extraType();
		if (x == ExtraType.PENALTY) {
			throw bad(idx, "Penalty runs are a separate PENALTY event");
		}
		if (x == null && in.extraRuns() != 0) {
			throw bad(idx, "extraRuns needs an extraType");
		}
		if (x != null && in.extraRuns() < 1) {
			throw bad(idx, x + " needs extraRuns of at least 1");
		}
		if ((x == ExtraType.WIDE || x == ExtraType.BYE || x == ExtraType.LEG_BYE) && in.runsOffBat() != 0) {
			throw bad(idx, x + " cannot carry runs off the bat");
		}
		boolean wicket = Boolean.TRUE.equals(in.wicket());
		if (!wicket && (in.wicketType() != null || in.dismissedPlayerId() != null)) {
			throw bad(idx, "wicketType and dismissedPlayerId need wicket=true");
		}
		if (wicket) {
			WicketType w = in.wicketType();
			if (w == null) {
				throw bad(idx, "A wicket needs wicketType");
			}
			if (x == ExtraType.WIDE && !WIDE_OK.contains(w) || x == ExtraType.NO_BALL && !NO_BALL_OK.contains(w)) {
				throw bad(idx, w + " is not possible off a " + x);
			}
			UUID out = in.dismissedPlayerId() != null ? in.dismissedPlayerId() : in.strikerId();
			if (!out.equals(in.strikerId()) && !out.equals(in.nonStrikerId())) {
				throw bad(idx, "The dismissed player must be at the crease");
			}
			e.setWicket(true);
			e.setWicketType(w);
			e.setDismissedPlayerId(out);
		}
		if (in.fielderId() != null && !field.contains(in.fielderId())) {
			throw bad(idx, "The fielder must be in the fielding team's squad");
		}
		e.setBattingTeamId(in.battingTeamId());
		e.setStrikerId(in.strikerId());
		e.setNonStrikerId(in.nonStrikerId());
		e.setBowlerId(in.bowlerId());
		e.setRunsOffBat(in.runsOffBat().shortValue());
		e.setExtraType(x);
		e.setExtraRuns(in.extraRuns().shortValue());
		e.setFielderId(in.fielderId());
		e.setWagonX(in.wagonX() == null ? null : in.wagonX().shortValue());
		e.setWagonY(in.wagonY() == null ? null : in.wagonY().shortValue());
	}

	private void requireTeam(int idx, UUID team, CricketMatch m) {
		if (team == null || !(team.equals(m.getHomeTeamId()) || team.equals(m.getAwayTeamId()))) {
			throw bad(idx, "battingTeamId must be one of the two teams in this match");
		}
	}

	private Set<UUID> squadOf(UUID teamId) {
		return squads.findByIdTeamId(teamId).stream().map(s -> s.getId().getPlayerId()).collect(Collectors.toSet());
	}

	private Tournament tournament(CricketMatch m) {
		return tournaments.findById(m.getTournamentId()).orElseThrow(() -> notFound("Tournament"));
	}

	private void authorize(UUID callerId, CricketMatch m, Tournament t) {
		boolean scorer = callerId.equals(m.getAssignedScorerId());
		if (!scorer && !scope.canAdminister(callerId, t.getHostOrgId())) {
			throw OrgScopeEvaluator.forbidden();
		}
	}

	private static void afterCommit(Runnable r) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					try {
						r.run();
					} catch (RuntimeException ex) {
						// The commit already happened; fans catch up from the stored projection.
					}
				}
			});
		} else {
			r.run();
		}
	}

	private static ApiException bad(int idx, String msg) {
		return unprocessable("INVALID_EVENT", "events[" + idx + "]: " + msg);
	}

	private static ApiException unprocessable(String code, String msg) {
		return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, msg);
	}

	private static ApiException conflict(String code, String msg) {
		return new ApiException(HttpStatus.CONFLICT, code, msg);
	}

	private static ApiException notFound(String what) {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found");
	}
}
