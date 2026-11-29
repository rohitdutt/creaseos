package com.inningshq.creaseos.standings;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MatchTeamStatsRepository extends JpaRepository<MatchTeamStats, UUID> {

	@Query("select s from MatchTeamStats s, CricketMatch m where s.matchId = m.id and m.tournamentId = :tournamentId")
	List<MatchTeamStats> findByTournament(UUID tournamentId);
}
