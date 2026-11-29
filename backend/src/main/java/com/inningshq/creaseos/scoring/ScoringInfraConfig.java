package com.inningshq.creaseos.scoring;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class ScoringInfraConfig {

	private static final Logger log = LoggerFactory.getLogger(ScoringInfraConfig.class);

	/** Receives every node's score updates and forwards them to the viewers connected to this node. */
	@Bean
	@ConditionalOnProperty(name = "app.redis.pubsub.enabled", havingValue = "true", matchIfMissing = true)
	RedisMessageListenerContainer scorecardListener(RedisConnectionFactory cf, SseHub hub) {
		RedisMessageListenerContainer c = new RedisMessageListenerContainer();
		c.setConnectionFactory(cf);
		c.setRecoveryInterval(5_000L);
		c.addMessageListener((message, pattern) -> {
			try {
				String channel = new String(message.getChannel(), StandardCharsets.UTF_8);
				UUID matchId = UUID.fromString(channel.substring(ResilientLiveCache.CHANNEL_PREFIX.length()));
				hub.broadcast(matchId, new String(message.getBody(), StandardCharsets.UTF_8));
			} catch (RuntimeException e) {
				log.warn("Ignoring malformed live-score message: {}", e.toString());
			}
		}, new PatternTopic(ResilientLiveCache.CHANNEL_PREFIX + "*"));
		return c;
	}
}
