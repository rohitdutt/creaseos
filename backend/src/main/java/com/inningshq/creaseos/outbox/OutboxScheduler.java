package com.inningshq.creaseos.outbox;

import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxScheduler {

	private final OutboxProcessor processor;

	public OutboxScheduler(OutboxProcessor processor) {
		this.processor = processor;
	}

	@Scheduled(fixedDelayString = "${app.outbox.poll-ms:5000}", initialDelayString = "${app.outbox.poll-ms:5000}")
	void poll() {
		while (processor.runOnce() > 0) {
			// keep draining while there is a backlog
		}
	}

	@Scheduled(fixedDelay = 3_600_000L, initialDelay = 600_000L)
	void purge() {
		processor.purgeProcessed(Duration.ofDays(14));
	}
}
