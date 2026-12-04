package com.inningshq.creaseos.tournament;

import com.inningshq.creaseos.player.AgeGroup;
import com.inningshq.creaseos.player.KycStatus;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class TournamentDtos {

	private TournamentDtos() {
	}

	public record CreateTournamentRequest(@NotNull UUID hostOrgId, @NotNull UUID seasonId,
			@NotBlank @Size(max = 200) String name, @NotNull CompetitionLevel competitionLevel,
			@NotNull AgeGroup ageGroup, @NotNull TournamentFormat format, BallType ballType, Integer oversPerInnings,
			KycPolicy kycPolicy, Rules.SquadRules squadRules, Rules.PointsRules pointsRules, LocalDate startDate,
			LocalDate endDate) {
	}

	public record TournamentView(UUID id, UUID hostOrgId, UUID seasonId, String name,
			CompetitionLevel competitionLevel, AgeGroup ageGroup, TournamentFormat format, BallType ballType,
			Integer oversPerInnings, KycPolicy kycPolicy, Rules.SquadRules squadRules, Rules.PointsRules pointsRules,
			LocalDate startDate, LocalDate endDate, TournamentStatus status) {
		static TournamentView of(Tournament t) {
			return new TournamentView(t.getId(), t.getHostOrgId(), t.getSeasonId(), t.getName(),
					t.getCompetitionLevel(), t.getAgeGroup(), t.getFormat(), t.getBallType(), t.getOversPerInnings(),
					t.getKycPolicy(), t.squadRules(), t.pointsRules(), t.getStartDate(), t.getEndDate(), t.getStatus());
		}
	}

	public record StatusRequest(@NotNull TournamentStatus status) {
	}

	public record CreateTeamRequest(@NotNull UUID representingOrgId, @NotBlank @Size(max = 150) String teamName,
			@Size(max = 32) String groupName) {
	}

	public record TeamView(UUID id, UUID tournamentId, UUID representingOrgId, String teamName, String groupName) {
		static TeamView of(TournamentTeam t) {
			return new TeamView(t.getId(), t.getTournamentId(), t.getRepresentingOrgId(), t.getTeamName(), t.getGroupName());
		}
	}

	/** Identify the player by UUID or by their human-readable code (e.g. MP-2026-000142); exactly one is required. */
	public record AddSquadPlayerRequest(UUID playerId, @Size(max = 32) String playerCode, Boolean captain,
			Boolean wicketKeeper) {

		@AssertTrue(message = "give exactly one of playerId or playerCode")
		boolean isExactlyOnePlayerReference() {
			return (playerId != null) != (playerCode != null && !playerCode.isBlank());
		}
	}

	public record SquadPlayerView(UUID playerId, boolean captain, boolean wicketKeeper, String playerName,
			String playerCode, KycStatus kycStatus) {
	}

	/** A team as the organisers see it, with how far its squad has been filled. */
	public record TeamSummary(UUID id, UUID tournamentId, UUID representingOrgId, String representingOrgName,
			String teamName, String groupName, long squadSize) {
	}

	public record CreateMatchRequest(@NotNull UUID homeTeamId, @NotNull UUID awayTeamId, UUID venueId,
			@NotNull Instant scheduledStart, UUID assignedScorerId, UUID umpire1Id, UUID umpire2Id,
			UUID matchRefereeId) {
	}

	public record MatchView(UUID id, UUID tournamentId, UUID homeTeamId, UUID awayTeamId, UUID venueId,
			Instant scheduledStart, MatchStatus status) {
	}

	/** Public fixture row: team names and venue, no officials or personal data. */
	public record FixtureView(UUID id, UUID homeTeamId, String homeTeam, UUID awayTeamId, String awayTeam,
			String groupName, String venue, Instant scheduledStart, MatchStatus status, String resultSummary,
			UUID winnerTeamId) {
	}
}
