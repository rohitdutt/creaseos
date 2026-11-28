package com.inningshq.creaseos.scoring;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public final class ScoringRepositories {

	private ScoringRepositories() {
	}

	public interface BallEventRepository extends JpaRepository<BallEvent, UUID> {
		List<BallEvent> findByMatchIdOrderBySeqNoAsc(UUID matchId);

		@Query("select coalesce(max(b.seqNo), 0) from BallEvent b where b.matchId = :matchId")
		int maxSeq(UUID matchId);

		@Query("select b.clientEventUuid from BallEvent b where b.matchId = :matchId and b.clientEventUuid in :ids")
		List<UUID> existingClientIds(UUID matchId, java.util.Collection<UUID> ids);

		@Query("select b.targetEventUuid from BallEvent b where b.matchId = :matchId and b.eventType = com.inningshq.creaseos.scoring.BallEventType.UNDO")
		List<UUID> undoneTargets(UUID matchId);

		@Query("select b from BallEvent b where b.matchId = :matchId and b.clientEventUuid in :ids")
		List<BallEvent> findByClientIds(UUID matchId, java.util.Collection<UUID> ids);
	}

	public interface ScorecardRepository extends JpaRepository<MatchScorecard, UUID> {
	}

	public interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {
	}
}
