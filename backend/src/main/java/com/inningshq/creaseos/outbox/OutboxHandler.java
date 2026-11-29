package com.inningshq.creaseos.outbox;

import com.inningshq.creaseos.scoring.OutboxEvent;

/** Consumes one kind of outbox event. Delivery is at least once, so handlers must be idempotent. */
public interface OutboxHandler {

	boolean supports(String eventType);

	void handle(OutboxEvent event) throws Exception;
}
