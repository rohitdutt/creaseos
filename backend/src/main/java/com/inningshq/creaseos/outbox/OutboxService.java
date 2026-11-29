package com.inningshq.creaseos.outbox;

import com.inningshq.creaseos.scoring.OutboxEvent;
import com.inningshq.creaseos.scoring.ScoringRepositories.OutboxRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxService {

	private final OutboxRepository repo;

	public OutboxService(OutboxRepository repo) {
		this.repo = repo;
	}

	/** Must run in the caller's transaction: the event commits or rolls back with the change that caused it. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void add(String aggregateType, UUID aggregateId, String eventType, String payloadJson) {
		OutboxEvent e = new OutboxEvent();
		e.setAggregateType(aggregateType);
		e.setAggregateId(aggregateId);
		e.setEventType(eventType);
		e.setPayload(payloadJson);
		repo.save(e);
	}
}
