package com.inningshq.creaseos.scoring;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis-backed {@link LiveCache} behind a small circuit breaker. After a few consecutive failures Redis is skipped
 * for a cool-down period, so a dead Redis costs one timeout per window instead of one per request. Scoring and
 * reading never depend on it: callers fall back to MySQL and to in-process SSE fan-out.
 */
@Component
public class ResilientLiveCache implements LiveCache {

	static final String KEY_PREFIX = "creaseos:scorecard:";
	public static final String CHANNEL_PREFIX = "creaseos:match:";

	private static final Logger log = LoggerFactory.getLogger(ResilientLiveCache.class);
	private static final int FAILURES_TO_OPEN = 3;
	private static final Duration COOL_DOWN = Duration.ofSeconds(30);
	private static final Duration TTL = Duration.ofMinutes(5);

	private final StringRedisTemplate redis;
	private final boolean enabled;
	private final boolean pubsub;
	private final AtomicInteger failures = new AtomicInteger();
	private final AtomicLong openUntilNanos = new AtomicLong();

	public ResilientLiveCache(StringRedisTemplate redis, @Value("${app.redis.enabled:true}") boolean enabled,
			@Value("${app.redis.pubsub.enabled:true}") boolean pubsub) {
		this.redis = redis;
		this.enabled = enabled;
		this.pubsub = pubsub;
	}

	@Override
	public Optional<String> get(UUID matchId) {
		return call(() -> Optional.ofNullable(redis.opsForValue().get(KEY_PREFIX + matchId)), Optional.empty());
	}

	@Override
	public void put(UUID matchId, String json) {
		call(() -> {
			redis.opsForValue().set(KEY_PREFIX + matchId, json, TTL);
			return null;
		}, null);
	}

	@Override
	public boolean publish(UUID matchId, String json) {
		if (!pubsub) {
			return false;
		}
		return call(() -> {
			redis.convertAndSend(CHANNEL_PREFIX + matchId, json);
			return Boolean.TRUE;
		}, Boolean.FALSE);
	}

	boolean isOpen() {
		return System.nanoTime() - openUntilNanos.get() < 0;
	}

	private <T> T call(java.util.function.Supplier<T> op, T fallback) {
		if (!enabled || isOpen()) {
			return fallback;
		}
		try {
			T result = op.get();
			failures.set(0);
			return result;
		} catch (RuntimeException e) {
			if (failures.incrementAndGet() >= FAILURES_TO_OPEN) {
				openUntilNanos.set(System.nanoTime() + COOL_DOWN.toNanos());
				failures.set(0);
				log.warn("Redis unavailable, skipping it for {}s: {}", COOL_DOWN.toSeconds(), e.toString());
			} else {
				log.debug("Redis call failed: {}", e.toString());
			}
			return fallback;
		}
	}
}
