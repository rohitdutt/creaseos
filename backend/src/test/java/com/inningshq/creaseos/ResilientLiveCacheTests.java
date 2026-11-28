package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.inningshq.creaseos.scoring.ResilientLiveCache;
import com.inningshq.creaseos.scoring.SseHub;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class ResilientLiveCacheTests {

	@Test
	@SuppressWarnings("unchecked")
	void aDeadRedisIsSkippedAfterThreeFailuresAndNeverThrows() {
		StringRedisTemplate redis = mock(StringRedisTemplate.class);
		ValueOperations<String, String> ops = mock(ValueOperations.class);
		when(redis.opsForValue()).thenReturn(ops);
		when(ops.get(anyString())).thenThrow(new RedisConnectionFailureException("down"));
		ResilientLiveCache cache = new ResilientLiveCache(redis, true, true);
		UUID id = UUID.randomUUID();

		for (int i = 0; i < 10; i++) {
			assertThat(cache.get(id)).isEmpty();
		}
		verify(ops, times(3)).get(anyString());
		assertThat(cache.publish(id, "{}")).isFalse();
	}

	@Test
	void disabledRedisIsNeverCalled() {
		StringRedisTemplate redis = mock(StringRedisTemplate.class);
		ResilientLiveCache cache = new ResilientLiveCache(redis, false, false);
		UUID id = UUID.randomUUID();
		cache.put(id, "{}");
		assertThat(cache.get(id)).isEmpty();
		assertThat(cache.publish(id, "{}")).isFalse();
		org.mockito.Mockito.verifyNoInteractions(redis);
	}

	@Test
	void hubCapsConnectionsAndCleansUp() {
		SseHub hub = new SseHub(1);
		UUID match = UUID.randomUUID();
		var first = hub.subscribe(match, "{\"x\":1}");
		assertThat(first).isNotNull();
		assertThat(hub.connections()).isEqualTo(1);
		assertThat(hub.subscribe(match, null)).isNull();
		hub.broadcast(match, "{\"x\":2}");
		first.complete();
		hub.broadcast(UUID.randomUUID(), "{}");
	}
}
