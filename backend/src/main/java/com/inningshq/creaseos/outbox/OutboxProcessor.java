package com.inningshq.creaseos.outbox;

import com.inningshq.creaseos.scoring.OutboxEvent;
import com.inningshq.creaseos.scoring.ScoringRepositories.OutboxRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Drains the transactional outbox. A batch is claimed with FOR UPDATE SKIP LOCKED, so any number of nodes can run it.
 * A failing event is retried with exponential backoff (30 s, 60 s, 2 min ... capped at 1 h) and moves to the dead-letter
 * state FAILED_DLQ after max attempts; an operator can retry it from the admin endpoint.
 */
@Service
public class OutboxProcessor {

	private static final Logger log = LoggerFactory.getLogger(OutboxProcessor.class);

	private final OutboxRepository repo;
	private final List<OutboxHandler> handlers;
	private final int batchSize;
	private final int maxAttempts;

	public OutboxProcessor(OutboxRepository repo, List<OutboxHandler> handlers,
			@Value("${app.outbox.batch-size:50}") int batchSize, @Value("${app.outbox.max-attempts:8}") int maxAttempts) {
		this.repo = repo;
		this.handlers = handlers;
		this.batchSize = batchSize;
		this.maxAttempts = maxAttempts;
	}

	/** @return how many events were handled (successfully or not) in this pass */
	@Transactional
	public int runOnce() {
		List<OutboxEvent> batch = repo.claim(Instant.now(), batchSize);
		for (OutboxEvent e : batch) {
			try {
				OutboxHandler h = handlers.stream().filter(x -> x.supports(e.getEventType())).findFirst()
						.orElseThrow(() -> new IllegalStateException("No handler for " + e.getEventType()));
				h.handle(e);
				e.setStatus("PROCESSED");
				e.setLastError(null);
			} catch (Exception ex) {
				fail(e, ex);
			}
			repo.save(e);
		}
		return batch.size();
	}

	private void fail(OutboxEvent e, Exception ex) {
		e.setRetryCount(e.getRetryCount() + 1);
		String msg = String.valueOf(ex);
		e.setLastError(msg.length() > 2000 ? msg.substring(0, 2000) : msg);
		if (e.getRetryCount() >= maxAttempts) {
			e.setStatus("FAILED_DLQ");
			log.error("Outbox event {} ({}) moved to the dead-letter state after {} attempts: {}", e.getId(), e.getEventType(),
					e.getRetryCount(), msg);
		} else {
			long seconds = Math.min(3600L, 30L << Math.min(e.getRetryCount() - 1, 10));
			e.setNextAttemptAt(Instant.now().plus(Duration.ofSeconds(seconds)));
			log.warn("Outbox event {} ({}) failed, retry {} in {}s: {}", e.getId(), e.getEventType(), e.getRetryCount(), seconds, msg);
		}
	}

	/** Puts a dead-lettered event back in the queue. */
	@Transactional
	public boolean retry(java.util.UUID id) {
		return repo.findById(id).filter(e -> "FAILED_DLQ".equals(e.getStatus())).map(e -> {
			e.setStatus("PENDING");
			e.setRetryCount(0);
			e.setNextAttemptAt(Instant.now());
			repo.save(e);
			return true;
		}).orElse(false);
	}

	@Transactional
	public int purgeProcessed(Duration olderThan) {
		return repo.purgeProcessed(Instant.now().minus(olderThan));
	}
}
