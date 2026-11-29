package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.inningshq.creaseos.scoring.ResilientLiveCache;
import com.inningshq.creaseos.scoring.SseHub;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/** Talks to a real Redis (REDIS_HOST/REDIS_PORT, default localhost:6379) and is skipped when none is reachable. */
class RedisLiveCacheIntegrationTests {

	LettuceConnectionFactory cf;
	StringRedisTemplate redis;

	@BeforeEach
	void connect() {
		String host = System.getenv().getOrDefault("REDIS_HOST", "localhost");
		int port = Integer.parseInt(System.getenv().getOrDefault("REDIS_PORT", "6379"));
		cf = new LettuceConnectionFactory(new RedisStandaloneConfiguration(host, port));
		cf.afterPropertiesSet();
		redis = new StringRedisTemplate(cf);
		redis.afterPropertiesSet();
		boolean up;
		try {
			up = "PONG".equals(cf.getConnection().ping());
		} catch (RuntimeException e) {
			up = false;
		}
		assumeTrue(up, "no Redis reachable");
	}

	@AfterEach
	void close() {
		if (cf != null) {
			cf.destroy();
		}
	}

	@Test
	void cacheRoundTripAndPubSubReachTheListener() throws Exception {
		ResilientLiveCache cache = new ResilientLiveCache(redis, true, true);
		UUID match = UUID.randomUUID();
		AtomicReference<String> got = new AtomicReference<>();
		CountDownLatch latch = new CountDownLatch(1);
		RedisMessageListenerContainer c = new RedisMessageListenerContainer();
		c.setConnectionFactory(cf);
		c.addMessageListener((m, p) -> {
			got.set(new String(m.getBody(), StandardCharsets.UTF_8));
			latch.countDown();
		}, new PatternTopic(ResilientLiveCache.CHANNEL_PREFIX + "*"));
		c.afterPropertiesSet();
		c.start();
		try {
			Thread.sleep(300);
			cache.put(match, "{\"a\":1}");
			assertThat(cache.get(match)).contains("{\"a\":1}");
			assertThat(cache.publish(match, "{\"a\":2}")).isTrue();
			assertThat(latch.await(3, TimeUnit.SECONDS)).isTrue();
			assertThat(got.get()).isEqualTo("{\"a\":2}");
		} finally {
			c.stop();
			c.destroy();
			redis.delete("creaseos:scorecard:" + match);
		}
		assertThat(new SseHub(10).connections()).isZero();
	}
}
