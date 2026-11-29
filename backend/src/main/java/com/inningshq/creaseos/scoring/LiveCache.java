package com.inningshq.creaseos.scoring;

import java.util.Optional;
import java.util.UUID;

/** Hot copy of the latest scorecard plus cross-node fan-out. Every method must be safe to call when Redis is down. */
public interface LiveCache {

	Optional<String> get(UUID matchId);

	void put(UUID matchId, String scorecardJson);

	/** @return true when the update was handed to the shared channel (every node, this one included, will receive it) */
	boolean publish(UUID matchId, String scorecardJson);
}
