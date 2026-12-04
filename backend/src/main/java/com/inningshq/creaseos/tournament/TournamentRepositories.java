package com.inningshq.creaseos.tournament;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public final class TournamentRepositories {

	private TournamentRepositories() {
	}

	public interface TournamentRepository extends JpaRepository<Tournament, UUID> {

		/** Public listing: tournaments hosted anywhere below {@code orgId} (or everywhere when null), never drafts. */
		@Query(value = "SELECT t.* FROM tournaments t WHERE t.status <> 'DRAFT' "
				+ "AND (:level IS NULL OR t.competition_level = :level) "
				+ "AND (:orgId IS NULL OR t.host_org_id IN (SELECT c.descendant_id FROM org_closure c WHERE c.ancestor_id = :orgId)) "
				+ "ORDER BY t.created_at DESC", nativeQuery = true)
		List<Tournament> findPublic(String level, UUID orgId);

		/** Everything, drafts included, hosted at {@code orgId} or below it. */
		@Query(value = "SELECT t.* FROM tournaments t JOIN org_closure c ON c.descendant_id = t.host_org_id "
				+ "WHERE c.ancestor_id = :orgId ORDER BY t.created_at DESC", nativeQuery = true)
		List<Tournament> findHostedWithin(UUID orgId);
	}

	public interface TeamRepository extends JpaRepository<TournamentTeam, UUID> {
		List<TournamentTeam> findByTournamentId(UUID tournamentId);

		boolean existsByTournamentIdAndRepresentingOrgIdAndTeamName(UUID tournamentId, UUID orgId, String name);
	}

	public interface SquadRepository extends JpaRepository<SquadPlayer, SquadPlayerId> {
		List<SquadPlayer> findByIdTeamId(UUID teamId);

		long countByIdTeamId(UUID teamId);

		@Query("select count(s) > 0 from SquadPlayer s, TournamentTeam t where s.id.teamId = t.id "
				+ "and t.tournamentId = :tournamentId and s.id.playerId = :playerId")
		boolean playerInTournament(UUID tournamentId, UUID playerId);
	}

	public interface MatchRepository extends JpaRepository<CricketMatch, UUID> {
		List<CricketMatch> findByTournamentIdOrderByScheduledStartAsc(UUID tournamentId);

		/** Serialises all writers of one match: scorers' batches and the Phase 5 lock. */
		@org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
		@Query("select m from CricketMatch m where m.id = :id")
		java.util.Optional<CricketMatch> lockById(UUID id);

		boolean existsByTournamentIdAndScheduledStartAndHomeTeamIdIn(UUID tournamentId, Instant start, Collection<UUID> teams);

		boolean existsByTournamentIdAndScheduledStartAndAwayTeamIdIn(UUID tournamentId, Instant start, Collection<UUID> teams);
	}
}
