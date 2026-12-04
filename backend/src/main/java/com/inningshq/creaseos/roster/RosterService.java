package com.inningshq.creaseos.roster;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.org.OrgClosureRepository;
import com.inningshq.creaseos.org.Organization;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.player.AgeGroup;
import com.inningshq.creaseos.player.Player;
import com.inningshq.creaseos.player.PlayerAccess;
import com.inningshq.creaseos.player.PlayerRepository;
import com.inningshq.creaseos.player.PlayerService;
import com.inningshq.creaseos.season.Season;
import com.inningshq.creaseos.season.SeasonRepository;
import com.inningshq.creaseos.security.OrgScopeEvaluator;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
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

/**
 * Multi-tier affiliations. One player can hold one active row per tier in a season label and age group: a school
 * side, a club side, a division squad and a state squad, but never two clubs.
 */
@Service
public class RosterService {

	public record SubmitRosterRequest(@NotNull UUID playerId, @NotNull UUID memberOrgId,
			@NotNull AffiliationTier affiliationTier, @NotNull UUID seasonId, @NotNull AgeGroup ageGroup) {
	}

	public record RosterView(UUID id, UUID playerId, UUID memberOrgId, AffiliationTier affiliationTier, UUID seasonId,
			String seasonLabel, AgeGroup ageGroup, RosterStatus status, UUID approvedBy, String playerName,
			String playerCode) {
	}

	private static final Set<RosterStatus> ACTIVE = Set.of(RosterStatus.SUBMITTED, RosterStatus.APPROVED);

	private final OrgRosterRepository rosters;
	private final OrgRepository orgs;
	private final SeasonRepository seasons;
	private final OrgClosureRepository closure;
	private final OrgScopeEvaluator scope;
	private final PlayerAccess playerAccess;
	private final PlayerService playerService;
	private final PlayerRepository players;

	public RosterService(OrgRosterRepository rosters, OrgRepository orgs, SeasonRepository seasons,
			OrgClosureRepository closure, OrgScopeEvaluator scope, PlayerAccess playerAccess,
			PlayerService playerService, PlayerRepository players) {
		this.rosters = rosters;
		this.orgs = orgs;
		this.seasons = seasons;
		this.closure = closure;
		this.scope = scope;
		this.playerAccess = playerAccess;
		this.playerService = playerService;
		this.players = players;
	}

	@Transactional
	public RosterView submit(SubmitRosterRequest req, UUID callerId) {
		Organization org = orgs.findById(req.memberOrgId()).orElseThrow(() -> notFound("Organization"));
		Player player = playerAccess.load(req.playerId());
		Season season = seasons.findById(req.seasonId()).orElseThrow(() -> notFound("Season"));

		boolean allowed = req.affiliationTier().isSelection() ? scope.canSelect(callerId, org.getId())
				: scope.canManageInstitution(callerId, org.getId());
		if (!allowed) {
			throw OrgScopeEvaluator.forbidden();
		}
		if (!req.affiliationTier().accepts(org.getOrgType())) {
			throw unprocessable("TIER_ORG_MISMATCH",
					"A " + org.getOrgType() + " cannot field a " + req.affiliationTier() + " side");
		}
		if (closure.depth(season.getOrgId(), org.getId()) < 0) {
			throw unprocessable("SEASON_NOT_APPLICABLE",
					"The season belongs to an organization that is not this organization or one of its parents");
		}
		if (!req.ageGroup().isEligible(player.getDateOfBirth(), player.getGender(), season.getAgeCutoffDate())) {
			throw unprocessable("AGE_INELIGIBLE", "The player is not eligible for " + req.ageGroup()
					+ " on the season cutoff date " + season.getAgeCutoffDate());
		}
		if (rosters.existsByPlayerIdAndSeasonLabelAndAffiliationTierAndAgeGroupAndStatusIn(player.getId(),
				season.getName(), req.affiliationTier(), req.ageGroup(), ACTIVE)) {
			throw conflict();
		}
		OrgRoster r = new OrgRoster();
		r.setPlayerId(player.getId());
		r.setMemberOrgId(org.getId());
		r.setAffiliationTier(req.affiliationTier());
		r.setSeasonId(season.getId());
		r.setSeasonLabel(season.getName());
		r.setAgeGroup(req.ageGroup());
		try {
			return view(rosters.saveAndFlush(r));
		} catch (DataIntegrityViolationException e) {
			throw conflict();
		}
	}

	@Transactional(readOnly = true)
	public List<RosterView> list(UUID orgId, UUID seasonId, AffiliationTier tier, AgeGroup ageGroup, UUID callerId) {
		if (!scope.canManageInstitution(callerId, orgId) && !scope.canSelect(callerId, orgId)) {
			throw OrgScopeEvaluator.forbidden();
		}
		return rosters.findByMemberOrgIdOrderByCreatedAtAsc(orgId).stream()
				.filter(r -> seasonId == null || r.getSeasonId().equals(seasonId))
				.filter(r -> tier == null || r.getAffiliationTier() == tier)
				.filter(r -> ageGroup == null || r.getAgeGroup() == ageGroup)
				.collect(Collectors.collectingAndThen(Collectors.toList(), this::views));
	}

	private RosterView view(OrgRoster r) {
		return views(List.of(r)).get(0);
	}

	private List<RosterView> views(List<OrgRoster> entries) {
		Map<UUID, PlayerRepository.NameRow> names = entries.isEmpty() ? Map.of()
				: players.namesOf(entries.stream().map(OrgRoster::getPlayerId).collect(Collectors.toSet())).stream()
						.collect(Collectors.toMap(PlayerRepository.NameRow::getId, Function.identity()));
		return entries.stream().map(r -> {
			PlayerRepository.NameRow n = names.get(r.getPlayerId());
			return new RosterView(r.getId(), r.getPlayerId(), r.getMemberOrgId(), r.getAffiliationTier(),
					r.getSeasonId(), r.getSeasonLabel(), r.getAgeGroup(), r.getStatus(), r.getApprovedBy(),
					n == null ? null : n.getName(), n == null ? null : n.getCode());
		}).toList();
	}

	/** Approver: administrators over the org; a school may also approve its own school side. */
	@Transactional
	public RosterView approve(UUID rosterId, UUID callerId) {
		OrgRoster r = loadDecidable(rosterId, callerId);
		if (r.getStatus() == RosterStatus.REJECTED || r.getStatus() == RosterStatus.TRANSFERRED) {
			throw new ApiException(HttpStatus.CONFLICT, "INVALID_TRANSITION", "A " + r.getStatus() + " roster entry cannot be approved");
		}
		if (r.getStatus() != RosterStatus.APPROVED) {
			r.setStatus(RosterStatus.APPROVED);
			r.setApprovedBy(callerId);
			r = rosters.saveAndFlush(r);
			Player p = playerAccess.load(r.getPlayerId());
			playerService.addPlayerMembership(p.getUserId(), r.getMemberOrgId(), callerId);
		}
		return view(r);
	}

	@Transactional
	public RosterView reject(UUID rosterId, UUID callerId) {
		OrgRoster r = loadDecidable(rosterId, callerId);
		if (r.getStatus() != RosterStatus.SUBMITTED) {
			throw new ApiException(HttpStatus.CONFLICT, "INVALID_TRANSITION", "Only a submitted roster entry can be rejected");
		}
		r.setStatus(RosterStatus.REJECTED);
		r.setApprovedBy(callerId);
		return view(rosters.saveAndFlush(r));
	}

	private OrgRoster loadDecidable(UUID rosterId, UUID callerId) {
		OrgRoster r = rosters.findById(rosterId).orElseThrow(() -> notFound("Roster entry"));
		boolean ok = scope.canAdminister(callerId, r.getMemberOrgId())
				|| (r.getAffiliationTier() == AffiliationTier.SCHOOL
						&& scope.canManageInstitution(callerId, r.getMemberOrgId()));
		if (!ok) {
			throw OrgScopeEvaluator.forbidden();
		}
		return r;
	}

	private static ApiException conflict() {
		return new ApiException(HttpStatus.CONFLICT, "ROSTER_CONFLICT",
				"The player already has an active entry for this tier, season and age group");
	}

	private static ApiException unprocessable(String code, String msg) {
		return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, msg);
	}

	private static ApiException notFound(String what) {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found");
	}
}
