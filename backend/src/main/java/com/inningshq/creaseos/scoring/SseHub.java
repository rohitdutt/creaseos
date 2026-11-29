package com.inningshq.creaseos.scoring;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** In-process registry of live-score viewers. Redis pub/sub (or the local fallback) feeds {@link #broadcast}. */
@Component
public class SseHub {

	private static final Logger log = LoggerFactory.getLogger(SseHub.class);

	private final Map<UUID, Set<SseEmitter>> byMatch = new ConcurrentHashMap<>();
	private final AtomicInteger total = new AtomicInteger();
	private final int maxConnections;

	public SseHub(@Value("${app.sse.max-connections:5000}") int maxConnections) {
		this.maxConnections = maxConnections;
	}

	/** @return null when the node is at capacity */
	public SseEmitter subscribe(UUID matchId, String initialJson) {
		if (total.incrementAndGet() > maxConnections) {
			total.decrementAndGet();
			return null;
		}
		SseEmitter emitter = new SseEmitter(30L * 60 * 1000);
		Set<SseEmitter> set = byMatch.computeIfAbsent(matchId, k -> new CopyOnWriteArraySet<>());
		set.add(emitter);
		Runnable cleanup = () -> remove(matchId, emitter);
		emitter.onCompletion(cleanup);
		emitter.onTimeout(cleanup);
		emitter.onError(e -> cleanup.run());
		if (initialJson != null && !send(emitter, "scorecard", initialJson)) {
			cleanup.run();
		}
		return emitter;
	}

	public void broadcast(UUID matchId, String json) {
		Set<SseEmitter> set = byMatch.get(matchId);
		if (set == null) {
			return;
		}
		for (SseEmitter e : List.copyOf(set)) {
			if (!send(e, "scorecard", json)) {
				remove(matchId, e);
			}
		}
	}

	@Scheduled(fixedDelay = 20_000)
	void heartbeat() {
		byMatch.forEach((id, set) -> {
			for (SseEmitter e : List.copyOf(set)) {
				try {
					e.send(SseEmitter.event().comment("ping"));
				} catch (IOException | IllegalStateException ex) {
					remove(id, e);
				}
			}
		});
	}

	public int connections() {
		return total.get();
	}

	private boolean send(SseEmitter e, String name, String json) {
		try {
			e.send(SseEmitter.event().name(name).data(json));
			return true;
		} catch (IOException | IllegalStateException ex) {
			return false;
		}
	}

	private void remove(UUID matchId, SseEmitter e) {
		Set<SseEmitter> set = byMatch.get(matchId);
		if (set != null && set.remove(e)) {
			total.decrementAndGet();
			if (set.isEmpty()) {
				byMatch.remove(matchId, set);
			}
			log.trace("SSE viewer left match {}", matchId);
		}
	}
}
