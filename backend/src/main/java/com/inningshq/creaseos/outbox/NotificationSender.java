package com.inningshq.creaseos.outbox;

import java.util.UUID;

@FunctionalInterface
public interface NotificationSender {

	void send(String eventType, UUID aggregateId, String payloadJson) throws Exception;
}
