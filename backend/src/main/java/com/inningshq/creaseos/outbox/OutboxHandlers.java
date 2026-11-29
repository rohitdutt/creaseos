package com.inningshq.creaseos.outbox;

import com.inningshq.creaseos.scoring.OutboxEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OutboxHandlers {

	private static final Logger log = LoggerFactory.getLogger(OutboxHandlers.class);

	/** Live scores are pushed straight after commit (SSE, Redis); this row is the durable record for later consumers. */
	@Bean
	OutboxHandler scorecardUpdatedHandler() {
		return new OutboxHandler() {
			@Override
			public boolean supports(String t) {
				return "SCORECARD_UPDATED".equals(t);
			}

			@Override
			public void handle(OutboxEvent e) {
			}
		};
	}

	/** Hook for email, push or WhatsApp delivery of notices; today it logs. Plug a NotificationSender in here. */
	@Bean
	OutboxHandler noticeHandler(NotificationSender sender) {
		return new OutboxHandler() {
			@Override
			public boolean supports(String t) {
				return "NOTICE_PUBLISHED".equals(t) || "NOTICE_UPDATED".equals(t);
			}

			@Override
			public void handle(OutboxEvent e) throws Exception {
				sender.send(e.getEventType(), e.getAggregateId(), e.getPayload());
			}
		};
	}

	@Bean
	NotificationSender loggingNotificationSender() {
		return (type, id, payload) -> log.info("Notification {} for {}: {}", type, id, payload);
	}
}
