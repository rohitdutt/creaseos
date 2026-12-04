package com.inningshq.creaseos.tournament;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.org.OrgClosureRepository;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.org.Organization;
import com.inningshq.creaseos.player.KycStatus;
import com.inningshq.creaseos.player.Player;
import com.inningshq.creaseos.player.PlayerAccess;
import com.inningshq.creaseos.player.PlayerRepository;
import com.inningshq.creaseos.roster.AffiliationTier;
import com.inningshq.creaseos.roster.OrgRoster;
import com.inningshq.creaseos.roster.OrgRosterRepository;
import com.inningshq.creaseos.roster.RosterStatus;
import com.inningshq.creaseos.season.Season;
import com.inningshq.creaseos.season.SeasonRepository;
import com.inningshq.creaseos.security.OrgScopeEvaluator;
import com.inningshq.creaseos.security.Role;
import com.inningshq.creaseos.tournament.TournamentDtos.AddSquadPlayerRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.CreateMatchRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.CreateTeamRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.CreateTournamentRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.FixtureView;
import com.inningshq.creaseos.tournament.TournamentDtos.MatchView;
import com.inningshq.creaseos.tournament.TournamentDtos.SquadPlayerView;
import com.inningshq.creaseos.tournament.TournamentDtos.TeamSummary;
import com.inningshq.creaseos.tournament.TournamentDtos.TeamView;
import com.inningshq.creaseos.tournament.TournamentDtos.TournamentView;
import com.inningshq.creaseos.tournament.TournamentRepositories.MatchRepository;
import com.inningshq.creaseos.tournament.TournamentRepositories.SquadRepository;
import com.inningshq.creaseos.tournament.TournamentRepositories.TeamRepository;
import com.inningshq.creaseos.tournament.TournamentRepositories.TournamentRepository;
import com.inningshq.creaseos.user.UserRepository;
import com.inningshq.creaseos.venue.Venue;
import com.inningshq.creaseos.venue.VenueController.VenueRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TournamentService {

	private static final Set<TournamentStatus> OPEN_FOR_TEAMS = Set.of(TournamentStatus.DRAFT, TournamentStatus.REGISTRATION_OPEN);
	private static final Set<TournamentStatus> CLOSED = Set.of(TournamentStatus.COMPLETED, TournamentStatus.ARCHIVED);
	private static final Map<TournamentStatus, Set<TournamentStatus>> NEXT = Map.of(
			TournamentStatus.DRAFT, Set.of(TournamentStatus.REGISTRATION_OPEN, TournamentStatus.ONGOING),
			TournamentStatus.REGISTRATION_OPEN, Set.of(TournamentStatus.ONGOING),
			TournamentStatus.ONGOING, Set.of(TournamentStatus.COMPLETED),
			TournamentStatus.COMPLETED, Set.of(TournamentStatus.ARCHIVED),
			TournamentStatus.ARCHIVED, Set.of());

	private final TournamentRepository tournaments;
	private final TeamRepository teams;
	private final SquadRepository squads;
	private final MatchRepository matches;
	private final VenueRepository venues;
	private final OrgRepository orgs;
	private final SeasonRepository seasons;
	private final OrgClosureRepository closure;
	private final OrgScopeEvaluator scope;
	private final PlayerAccess playerAccess;
	private final OrgRosterRepository rosters;
	private final UserRepository users;
	private final PlayerRepository players;

	public TournamentService(TournamentRepository tournaments, TeamRepository teams, SquadRepository squads,
			MatchRepository matches, VenueRepository venues, OrgRepository orgs, SeasonRepository seasons,
			OrgClosureRepository closure, OrgScopeEvaluator scope, PlayerAccess playerAccess,
			OrgRosterRepository rosters, UserRepository users, PlayerRepository players) {
		this.tournaments = tournaments;
		this.teams = teams;
		this.squads = squads;
		this.matches = matches;
		this.venues = venues;
		this.orgs = orgs;
		this.seasons = seasons;
		this.closure = closure;
		this.scope = scope;
		this.playerAccess = playerAccess;
		this.rosters = rosters;
		this.users = users;
		this.players = players;
	}

	// ---- tournaments -------------------------------------------------------------------------------------------

	@Transactional
	public TournamentView create(CreateTournamentRequest req, UUID callerId) {
		orgs.findById(req.hostOrgId()).orElseThrow(() -> notFound("Host organization"));
		scope.requireManageInstitution(callerId, req.hostOrgId());
		Season season = seasons.findById(req.seasonId()).orElseThrow(() -> notFound("Season"));
		if (closure.depth(season.getOrgId(), req.hostOrgId()) < 0) {
			throw unprocessable("SEASON_NOT_APPLICABLE", "The season must belong to the host organization or one of its parents");
		}
		Integer overs = oversFor(req);
		KycPolicy kyc = req.kycPolicy() != null ? req.kycPolicy()
				: CompetitionRules.strictKycRequired(req.competitionLevel()) ? KycPolicy.STRICT_ASSOCIATION_KYC
						: KycPolicy.BASIC_SCHOOL_ID;
		if (CompetitionRules.strictKycRequired(req.competitionLevel()) && kyc != KycPolicy.STRICT_ASSOCIATION_KYC) {
			throw unprocessable("INVALID_KYC_POLICY", req.competitionLevel() + " competitions require STRICT_ASSOCIATION_KYC");
		}
		Rules.SquadRules squad = req.squadRules() != null ? req.squadRules() : Rules.SquadRules.defaults();
		if (squad.playersPerSide() < 2 || squad.playersPerSide() > 11 || squad.maxSquadSize() < squad.playersPerSide()
				|| squad.maxSquadSize() > 30 || squad.maxOversPerBowler() < 1) {
			throw unprocessable("INVALID_SQUAD_RULES", "Check players_per_side (2-11), max_squad_size (>= players_per_side, <= 30) and max_overs_per_bowler");
		}
		Rules.PointsRules points = req.pointsRules() != null ? req.pointsRules() : Rules.PointsRules.defaults();
		if (req.startDate() != null && req.endDate() != null && req.endDate().isBefore(req.startDate())) {
			throw unprocessable("INVALID_DATES", "endDate must not be before startDate");
		}
		Tournament t = new Tournament();
		t.setHostOrgId(req.hostOrgId());
		t.setSeasonId(req.seasonId());
		t.setName(req.name().trim());
		t.setCompetitionLevel(req.competitionLevel());
		t.setAgeGroup(req.ageGroup());
		t.setFormat(req.format());
		t.setBallType(req.ballType() != null ? req.ballType() : BallType.LEATHER);
		t.setOversPerInnings(overs);
		t.setKycPolicy(kyc);
		t.setSquadRulesJson(Json.write(squad));
		t.setPointsRulesJson(Json.write(points));
		t.setStartDate(req.startDate());
		t.setEndDate(req.endDate());
		return TournamentView.of(tournaments.saveAndFlush(t));
	}

	private static Integer oversFor(CreateTournamentRequest req) {
		return switch (req.format()) {
			case T10 -> fixedOvers(req, 10);
			case T20 -> fixedOvers(req, 20);
			case ONE_DAY -> req.oversPerInnings() == null ? 50 : checkOvers(req.oversPerInnings());
			case CUSTOM_OVERS -> {
				if (req.oversPerInnings() == null) {
					throw unprocessable("OVERS_REQUIRED", "CUSTOM_OVERS needs oversPerInnings");
				}
				yield checkOvers(req.oversPerInnings());
			}
			case MULTI_DAY_2, MULTI_DAY_3, MULTI_DAY_4 -> {
				if (req.oversPerInnings() != null) {
					throw unprocessable("OVERS_NOT_ALLOWED", "Multi-day formats have unlimited overs per innings");
				}
				yield null;
			}
		};
	}

	private static Integer fixedOvers(CreateTournamentRequest req, int overs) {
		if (req.oversPerInnings() != null && req.oversPerInnings() != overs) {
			throw unprocessable("OVERS_MISMATCH", req.format() + " is " + overs + " overs per innings; use CUSTOM_OVERS for other lengths");
		}
		return overs;
	}

	private static Integer checkOvers(int overs) {
		if (overs < 1 || overs > 90) {
			throw unprocessable("INVALID_OVERS", "oversPerInnings must be between 1 and 90");
		}
		return overs;
	}

	@Transactional
	public TournamentView changeStatus(UUID id, TournamentStatus to, UUID callerId) {
		Tournament t = load(id);
		requireHostAccess(callerId, t);
		if (!NEXT.get(t.getStatus()).contains(to)) {
			throw new ApiException(HttpStatus.CONFLICT, "INVALID_TRANSITION", t.getStatus() + " cannot change to " + to);
		}
		t.setStatus(to);
		return TournamentView.of(tournaments.saveAndFlush(t));
	}

	// ---- organiser reads ----------------------------------------------------------------------------------------

	/** Tournaments hosted at or below an organization, drafts included. */
	@Transactional(readOnly = true)
	public List<TournamentView> hosted(UUID orgId, UUID callerId) {
		scope.requireManageInstitution(callerId, orgId);
		return tournaments.findHostedWithin(orgId).stream().map(TournamentView::of).toList();
	}

	@Transactional(readOnly = true)
	public TournamentView view(UUID id, UUID callerId) {
		Tournament t = load(id);
		requireVisible(callerId, t);
		return TournamentView.of(t);
	}

	@Transactional(readOnly = true)
	public List<TeamSummary> teamsOf(UUID tournamentId, UUID callerId) {
		Tournament t = load(tournamentId);
		requireVisible(callerId, t);
		List<TournamentTeam> found = teams.findByTournamentId(tournamentId);
		Map<UUID, String> orgNames = orgs.findAllById(found.stream().map(TournamentTeam::getRepresentingOrgId).toList())
				.stream().collect(Collectors.toMap(Organization::getId, Organization::getName));
		return found.stream()
				.sorted(java.util.Comparator.comparing(TournamentTeam::getTeamName, String.CASE_INSENSITIVE_ORDER))
				.map(x -> new TeamSummary(x.getId(), tournamentId, x.getRepresentingOrgId(),
						orgNames.get(x.getRepresentingOrgId()), x.getTeamName(), x.getGroupName(),
						squads.countByIdTeamId(x.getId())))
				.toList();
	}

	/** Published tournaments are public anyway; a draft is for its host and the institutions already entered. */
	private void requireVisible(UUID callerId, Tournament t) {
		if (t.getStatus() != TournamentStatus.DRAFT || scope.canManageInstitution(callerId, t.getHostOrgId())) {
			return;
		}
		boolean entered = teams.findByTournamentId(t.getId()).stream()
				.anyMatch(x -> scope.canManageInstitution(callerId, x.getRepresentingOrgId()));
		if (!entered) {
			throw OrgScopeEvaluator.forbidden();
		}
	}

	// ---- teams --------------------------------------------------------------------------------------------------

	/** The host registers teams at any time before the event closes; an institution may enter itself once registration is open. */
	@Transactional
	public TeamView addTeam(UUID tournamentId, CreateTeamRequest req, UUID callerId) {
		Tournament t = load(tournamentId);
		Organization org = orgs.findById(req.representingOrgId()).orElseThrow(() -> notFound("Organization"));
		boolean host = scope.canManageInstitution(callerId, t.getHostOrgId());
		boolean selfEntry = t.getStatus() == TournamentStatus.REGISTRATION_OPEN
				&& scope.canManageInstitution(callerId, org.getId());
		if (!host && !selfEntry) {
			throw OrgScopeEvaluator.forbidden();
		}
		if (!OPEN_FOR_TEAMS.contains(t.getStatus())) {
			throw new ApiException(HttpStatus.CONFLICT, "REGISTRATION_CLOSED", "Teams can no longer be added");
		}
		if (!CompetitionRules.teamAllowed(t.getCompetitionLevel(), org.getOrgType())) {
			throw unprocessable("TEAM_ORG_NOT_ALLOWED", "A " + org.getOrgType() + " cannot enter a " + t.getCompetitionLevel() + " competition");
		}
		String name = req.teamName().trim();
		if (teams.existsByTournamentIdAndRepresentingOrgIdAndTeamName(tournamentId, org.getId(), name)) {
			throw new ApiException(HttpStatus.CONFLICT, "TEAM_EXISTS", "This organization already has a team with that name");
		}
		TournamentTeam team = new TournamentTeam();
		team.setTournamentId(tournamentId);
		team.setRepresentingOrgId(org.getId());
		team.setTeamName(name);
		if (req.groupName() != null && !req.groupName().isBlank()) {
			team.setGroupName(req.groupName().trim());
		}
		try {
			return TeamView.of(teams.saveAndFlush(team));
		} catch (DataIntegrityViolationException e) {
			throw new ApiException(HttpStatus.CONFLICT, "TEAM_EXISTS", "This organization already has a team with that name");
		}
	}

	// ---- squads -------------------------------------------------------------------------------------------------

	@Transactional
	public SquadPlayerView addSquadPlayer(UUID tournamentId, UUID teamId, AddSquadPlayerRequest req, UUID callerId) {
		Tournament t = load(tournamentId);
		TournamentTeam team = loadTeam(tournamentId, teamId);
		requireTeamAccess(callerId, t, team);
		if (CLOSED.contains(t.getStatus())) {
			throw new ApiException(HttpStatus.CONFLICT, "TOURNAMENT_CLOSED", "The tournament is closed");
		}
		Player p = req.playerId() != null ? playerAccess.load(req.playerId()) : playerAccess.loadByCode(req.playerCode());
		Rules.SquadRules rules = t.squadRules();
		checkKyc(t, p);
		Season season = seasons.findById(t.getSeasonId()).orElseThrow();
		if (rules.enforceAgeCutoff() && !t.getAgeGroup().isEligible(p.getDateOfBirth(), p.getGender(), season.getAgeCutoffDate())) {
			throw unprocessable("AGE_INELIGIBLE", "The player is not eligible for " + t.getAgeGroup() + " on " + season.getAgeCutoffDate());
		}
		Organization repOrg = orgs.findById(team.getRepresentingOrgId()).orElseThrow();
		requireRoster(t, season, repOrg, p);
		if (squads.playerInTournament(tournamentId, p.getId())) {
			throw new ApiException(HttpStatus.CONFLICT, "PLAYER_ALREADY_IN_TOURNAMENT", "The player is already in a squad of this tournament");
		}
		if (squads.countByIdTeamId(teamId) >= rules.maxSquadSize()) {
			throw unprocessable("SQUAD_FULL", "The squad already has " + rules.maxSquadSize() + " players");
		}
		boolean captain = Boolean.TRUE.equals(req.captain());
		if (captain) {
			squads.findByIdTeamId(teamId).stream().filter(SquadPlayer::isCaptain).forEach(c -> {
				c.setCaptain(false);
				squads.save(c);
			});
		}
		SquadPlayer sp = new SquadPlayer();
		sp.setId(new SquadPlayerId(teamId, p.getId()));
		sp.setCaptain(captain);
		sp.setWicketKeeper(Boolean.TRUE.equals(req.wicketKeeper()));
		squads.saveAndFlush(sp);
		return squadViews(List.of(sp)).get(0);
	}

	@Transactional(readOnly = true)
	public List<SquadPlayerView> squad(UUID tournamentId, UUID teamId, UUID callerId) {
		Tournament t = load(tournamentId);
		TournamentTeam team = loadTeam(tournamentId, teamId);
		requireTeamAccess(callerId, t, team);
		return squadViews(squads.findByIdTeamId(teamId));
	}

	private List<SquadPlayerView> squadViews(List<SquadPlayer> entries) {
		Map<UUID, PlayerRepository.NameRow> names = entries.isEmpty() ? Map.of()
				: players.namesOf(entries.stream().map(s -> s.getId().getPlayerId()).toList()).stream()
						.collect(Collectors.toMap(PlayerRepository.NameRow::getId, Function.identity()));
		return entries.stream().map(s -> {
			PlayerRepository.NameRow n = names.get(s.getId().getPlayerId());
			return new SquadPlayerView(s.getId().getPlayerId(), s.isCaptain(), s.isWicketKeeper(),
					n == null ? null : n.getName(), n == null ? null : n.getCode(), n == null ? null : n.getKycStatus());
		}).toList();
	}

	@Transactional
	public void removeSquadPlayer(UUID tournamentId, UUID teamId, UUID playerId, UUID callerId) {
		Tournament t = load(tournamentId);
		TournamentTeam team = loadTeam(tournamentId, teamId);
		requireTeamAccess(callerId, t, team);
		if (t.getStatus() != TournamentStatus.DRAFT && t.getStatus() != TournamentStatus.REGISTRATION_OPEN) {
			throw new ApiException(HttpStatus.CONFLICT, "SQUAD_LOCKED", "Squads are locked once the tournament has started");
		}
		SquadPlayerId id = new SquadPlayerId(teamId, playerId);
		if (!squads.existsById(id)) {
			throw notFound("Squad player");
		}
		squads.deleteById(id);
	}

	private void checkKyc(Tournament t, Player p) {
		KycStatus s = p.getKycStatus();
		boolean ok = switch (t.getKycPolicy()) {
			case NONE -> true;
			case BASIC_SCHOOL_ID -> s == KycStatus.BASIC_VERIFIED || s == KycStatus.VERIFIED;
			case STRICT_ASSOCIATION_KYC -> s == KycStatus.VERIFIED;
		};
		if (!ok) {
			throw unprocessable("KYC_POLICY_VIOLATION", "This tournament requires " + t.getKycPolicy()
					+ " but the player's KYC status is " + s);
		}
	}

	/** The player must hold an approved roster entry with the team's organization for this season label and age group. */
	private void requireRoster(Tournament t, Season season, Organization repOrg, Player p) {
		AffiliationTier tier = AffiliationTier.forOrgType(repOrg.getOrgType());
		List<OrgRoster> entries = rosters.findByPlayerIdAndMemberOrgIdAndSeasonLabelAndStatus(p.getId(), repOrg.getId(),
				season.getName(), RosterStatus.APPROVED);
		boolean ok = entries.stream().anyMatch(r -> r.getAffiliationTier() == tier
				&& (t.getAgeGroup() == com.inningshq.creaseos.player.AgeGroup.OPEN || r.getAgeGroup() == t.getAgeGroup()));
		if (!ok) {
			throw unprocessable("NOT_ROSTERED", "The player has no approved " + tier + " roster entry with "
					+ repOrg.getName() + " for " + season.getName() + " " + t.getAgeGroup());
		}
	}

	// ---- fixtures -----------------------------------------------------------------------------------------------

	@Transactional
	public MatchView addMatch(UUID tournamentId, CreateMatchRequest req, UUID callerId) {
		Tournament t = load(tournamentId);
		requireHostAccess(callerId, t);
		if (CLOSED.contains(t.getStatus())) {
			throw new ApiException(HttpStatus.CONFLICT, "TOURNAMENT_CLOSED", "The tournament is closed");
		}
		if (req.homeTeamId().equals(req.awayTeamId())) {
			throw unprocessable("SAME_TEAM", "A team cannot play itself");
		}
		loadTeam(tournamentId, req.homeTeamId());
		loadTeam(tournamentId, req.awayTeamId());
		if (req.venueId() != null) {
			Venue v = venues.findById(req.venueId()).orElseThrow(() -> notFound("Venue"));
			if (!v.isActive()) {
				throw unprocessable("VENUE_INACTIVE", "The venue is not active");
			}
		}
		Set<UUID> both = Set.of(req.homeTeamId(), req.awayTeamId());
		if (matches.existsByTournamentIdAndScheduledStartAndHomeTeamIdIn(tournamentId, req.scheduledStart(), both)
				|| matches.existsByTournamentIdAndScheduledStartAndAwayTeamIdIn(tournamentId, req.scheduledStart(), both)) {
			throw new ApiException(HttpStatus.CONFLICT, "FIXTURE_CLASH", "One of the teams already plays at that time");
		}
		requireOfficial(req.assignedScorerId(), Role.SCORER, t);
		requireOfficial(req.umpire1Id(), Role.UMPIRE, t);
		requireOfficial(req.umpire2Id(), Role.UMPIRE, t);
		requireOfficial(req.matchRefereeId(), Role.MATCH_REFEREE, t);
		CricketMatch m = new CricketMatch();
		m.setTournamentId(tournamentId);
		m.setHomeTeamId(req.homeTeamId());
		m.setAwayTeamId(req.awayTeamId());
		m.setVenueId(req.venueId());
		m.setScheduledStart(req.scheduledStart());
		m.setAssignedScorerId(req.assignedScorerId());
		m.setUmpire1Id(req.umpire1Id());
		m.setUmpire2Id(req.umpire2Id());
		m.setMatchRefereeId(req.matchRefereeId());
		m = matches.saveAndFlush(m);
		return new MatchView(m.getId(), tournamentId, m.getHomeTeamId(), m.getAwayTeamId(), m.getVenueId(),
				m.getScheduledStart(), m.getStatus());
	}

	private void requireOfficial(UUID userId, Role role, Tournament t) {
		if (userId == null) {
			return;
		}
		if (!users.existsById(userId)) {
			throw notFound("Official");
		}
		if (!scope.hasRoleInSubtree(userId, t.getHostOrgId(), role)) {
			throw unprocessable("OFFICIAL_ROLE_MISSING", "The assigned user does not hold the " + role + " role for this organization");
		}
	}

	// ---- public ------------------------------------------------------------------------------------------------

	@Transactional(readOnly = true)
	public List<TournamentView> publicList(CompetitionLevel level, UUID orgId) {
		return tournaments.findPublic(level == null ? null : level.name(), orgId).stream().map(TournamentView::of).toList();
	}

	@Transactional(readOnly = true)
	public List<FixtureView> publicFixtures(UUID tournamentId) {
		Tournament t = tournaments.findById(tournamentId).filter(x -> x.getStatus() != TournamentStatus.DRAFT)
				.orElseThrow(() -> notFound("Tournament"));
		return fixturesFor(t);
	}

	/** The same fixture rows for organisers, who also need them while the tournament is still a draft. */
	@Transactional(readOnly = true)
	public List<FixtureView> fixtures(UUID tournamentId, UUID callerId) {
		Tournament t = load(tournamentId);
		requireVisible(callerId, t);
		return fixturesFor(t);
	}

	private List<FixtureView> fixturesFor(Tournament t) {
		Map<UUID, TournamentTeam> byId = teams.findByTournamentId(t.getId()).stream()
				.collect(Collectors.toMap(TournamentTeam::getId, Function.identity()));
		Map<UUID, Venue> venueById = venues.findAllById(matches.findByTournamentIdOrderByScheduledStartAsc(t.getId()).stream()
				.map(CricketMatch::getVenueId).filter(java.util.Objects::nonNull).collect(Collectors.toSet())).stream()
				.collect(Collectors.toMap(Venue::getId, Function.identity()));
		return matches.findByTournamentIdOrderByScheduledStartAsc(t.getId()).stream().map(m -> {
			TournamentTeam h = byId.get(m.getHomeTeamId());
			TournamentTeam a = byId.get(m.getAwayTeamId());
			Venue v = m.getVenueId() == null ? null : venueById.get(m.getVenueId());
			return new FixtureView(m.getId(), h.getId(), h.getTeamName(), a.getId(), a.getTeamName(), h.getGroupName(),
					v == null ? null : v.getName(), m.getScheduledStart(), m.getStatus(), m.getResultSummary(),
					m.getWinnerTeamId());
		}).toList();
	}

	// ---- helpers ------------------------------------------------------------------------------------------------

	private Tournament load(UUID id) {
		return tournaments.findById(id).orElseThrow(() -> notFound("Tournament"));
	}

	private TournamentTeam loadTeam(UUID tournamentId, UUID teamId) {
		return teams.findById(teamId).filter(x -> x.getTournamentId().equals(tournamentId))
				.orElseThrow(() -> notFound("Team"));
	}

	private void requireHostAccess(UUID callerId, Tournament t) {
		scope.requireManageInstitution(callerId, t.getHostOrgId());
	}

	private void requireTeamAccess(UUID callerId, Tournament t, TournamentTeam team) {
		if (!scope.canManageInstitution(callerId, team.getRepresentingOrgId())
				&& !scope.canManageInstitution(callerId, t.getHostOrgId())) {
			throw OrgScopeEvaluator.forbidden();
		}
	}

	private static ApiException unprocessable(String code, String msg) {
		return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, msg);
	}

	private static ApiException notFound(String what) {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found");
	}
}
