package com.inningshq.creaseos.standings;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.scoring.Scorecard;
import com.inningshq.creaseos.scoring.ScorecardJson;
import com.inningshq.creaseos.scoring.ScoringRepositories.ScorecardRepository;
import com.inningshq.creaseos.scoring.ScorecardProjector;
import com.inningshq.creaseos.scoring.MatchScorecard;
import com.inningshq.creaseos.security.OrgScopeEvaluator;
import com.inningshq.creaseos.tournament.CricketMatch;
import com.inningshq.creaseos.tournament.MatchStatus;
import com.inningshq.creaseos.tournament.Rules;
import com.inningshq.creaseos.tournament.Tournament;
import com.inningshq.creaseos.tournament.TournamentRepositories.MatchRepository;
import com.inningshq.creaseos.tournament.TournamentRepositories.TeamRepository;
import com.inningshq.creaseos.tournament.TournamentRepositories.TournamentRepository;
import com.inningshq.creaseos.tournament.TournamentStatus;
import com.inningshq.creaseos.tournament.TournamentTeam;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Locks finished matches (the official result) and serves standings built from the locked results only. */
@Service
public class StandingsService {

	public record LockRequest(Boolean noResult, String reason) {
	}

	public record LockView(UUID matchId, MatchStatus status, UUID winnerTeamId, String resultSummary,
			BigDecimal pointsHome, BigDecimal pointsAway) {
	}

	private final MatchRepository matches;
	private final TournamentRepository tournaments;
	private final TeamRepository teams;
	private final ScorecardRepository scorecards;
	private final MatchTeamStatsRepository stats;
	private final OrgScopeEvaluator scope;

	public StandingsService(MatchRepository matches, TournamentRepository tournaments, TeamRepository teams,
			ScorecardRepository scorecards, MatchTeamStatsRepository stats, OrgScopeEvaluator scope) {
		this.matches = matches;
		this.tournaments = tournaments;
		this.teams = teams;
		this.scorecards = scorecards;
		this.stats = stats;
		this.scope = scope;
	}

	@Transactional
	public LockView lock(UUID matchId, LockRequest req, UUID callerId) {
		CricketMatch m = matches.lockById(matchId).orElseThrow(() -> notFound("Match"));
		Tournament t = tournaments.findById(m.getTournamentId()).orElseThrow(() -> notFound("Tournament"));
		if (!callerId.equals(m.getMatchRefereeId()) && !scope.canAdminister(callerId, t.getHostOrgId())) {
			throw OrgScopeEvaluator.forbidden();
		}
		if (m.getStatus() == MatchStatus.LOCKED) {
			throw conflict("ALREADY_LOCKED", "This match is already locked");
		}
		boolean noResult = req != null && Boolean.TRUE.equals(req.noResult());
		if (!noResult && m.getStatus() != MatchStatus.COMPLETED) {
			throw conflict("NOT_COMPLETED", "Only a completed match can be locked; use noResult for an abandoned match");
		}
		Rules.PointsRules pr = t.pointsRules();
		Map<UUID, TournamentTeam> byId = teams.findByTournamentId(t.getId()).stream()
				.collect(Collectors.toMap(TournamentTeam::getId, Function.identity()));
		TournamentTeam home = byId.get(m.getHomeTeamId());
		TournamentTeam away = byId.get(m.getAwayTeamId());
		MatchResultCalculator.Result r;
		if (noResult) {
			r = MatchResultCalculator.noResult(home.getId(), away.getId(), req.reason(), pr);
		} else {
			Scorecard card = ScorecardJson.read(scorecards.findById(matchId).map(MatchScorecard::getScorecardJson)
					.orElseThrow(() -> conflict("NO_SCORECARD", "No scoring data for this match")));
			r = MatchResultCalculator.compute(card, home.getId(), away.getId(), home.getTeamName(), away.getTeamName(),
					ScorecardProjector.isLimitedOvers(t.getFormat()), t.getOversPerInnings(), t.squadRules().playersPerSide(), pr);
		}
		save(m.getId(), r.home());
		save(m.getId(), r.away());
		m.setStatus(MatchStatus.LOCKED);
		m.setLockedBy(callerId);
		m.setLockedAt(Instant.now());
		m.setWinnerTeamId(r.winnerTeamId());
		m.setResultSummary(r.summary());
		m.setPointsHome(BigDecimal.valueOf(r.home().points()));
		m.setPointsAway(BigDecimal.valueOf(r.away().points()));
		matches.save(m);
		return new LockView(m.getId(), m.getStatus(), m.getWinnerTeamId(), m.getResultSummary(), m.getPointsHome(),
				m.getPointsAway());
	}

	private void save(UUID matchId, MatchResultCalculator.TeamLine l) {
		MatchTeamStats s = new MatchTeamStats();
		s.setMatchId(matchId);
		s.setTeamId(l.teamId());
		s.setResult(l.result());
		s.setPoints(BigDecimal.valueOf(l.points()));
		s.setRunsFor(l.runsFor());
		s.setBallsFaced(l.ballsFaced());
		s.setRunsAgainst(l.runsAgainst());
		s.setBallsBowled(l.ballsBowled());
		s.setWicketsLost(l.wicketsLost());
		s.setWicketsTaken(l.wicketsTaken());
		stats.save(s);
	}

	@Transactional(readOnly = true)
	public List<StandingsCalculator.Row> standings(UUID tournamentId) {
		Tournament t = tournaments.findById(tournamentId).filter(x -> x.getStatus() != TournamentStatus.DRAFT)
				.orElseThrow(() -> notFound("Tournament"));
		List<StandingsCalculator.TeamRef> refs = teams.findByTournamentId(t.getId()).stream()
				.map(x -> new StandingsCalculator.TeamRef(x.getId(), x.getTeamName(), x.getGroupName())).toList();
		List<StandingsCalculator.Line> lines = stats.findByTournament(t.getId()).stream()
				.map(s -> new StandingsCalculator.Line(s.getTeamId(), s.getResult(), s.getPoints(), s.getRunsFor(),
						s.getBallsFaced(), s.getRunsAgainst(), s.getBallsBowled(), s.getWicketsLost(), s.getWicketsTaken()))
				.toList();
		return StandingsCalculator.compute(refs, lines, ScorecardProjector.isLimitedOvers(t.getFormat()));
	}

	private static ApiException conflict(String code, String msg) {
		return new ApiException(HttpStatus.CONFLICT, code, msg);
	}

	private static ApiException notFound(String what) {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found");
	}
}
