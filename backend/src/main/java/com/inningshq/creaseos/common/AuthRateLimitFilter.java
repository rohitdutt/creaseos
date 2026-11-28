package com.inningshq.creaseos.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * In-memory token bucket per client address for /api/v1/auth/**. Single-instance only; a shared
 * (Redis-backed) limiter replaces it when the Redis adapter lands. Behind a proxy the client address
 * must come from the forwarded headers configured on the server.
 */
@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

	private static final long IDLE_EVICT_NANOS = 10L * 60 * 1_000_000_000L;

	private static final class Bucket {
		double tokens;
		long lastNanos;
	}

	private final int perMinute;
	private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

	public AuthRateLimitFilter(@Value("${app.rate-limit.auth-per-minute:10}") int perMinute) {
		this.perMinute = perMinute;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !request.getRequestURI().startsWith("/api/v1/auth/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (!tryAcquire(request.getRemoteAddr())) {
			response.setStatus(429);
			response.setHeader("Retry-After", "60");
			response.setContentType("application/json");
			response.getOutputStream().write(
					"{\"success\":false,\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests\"}}"
							.getBytes(StandardCharsets.UTF_8));
			return;
		}
		chain.doFilter(request, response);
	}

	boolean tryAcquire(String key) {
		long now = System.nanoTime();
		if (buckets.size() > 10_000) {
			buckets.entrySet().removeIf(e -> now - e.getValue().lastNanos > IDLE_EVICT_NANOS);
		}
		Bucket b = buckets.computeIfAbsent(key, k -> {
			Bucket nb = new Bucket();
			nb.tokens = perMinute;
			nb.lastNanos = now;
			return nb;
		});
		synchronized (b) {
			double refill = (now - b.lastNanos) / 60_000_000_000.0 * perMinute;
			b.tokens = Math.min(perMinute, b.tokens + refill);
			b.lastNanos = now;
			if (b.tokens >= 1) {
				b.tokens -= 1;
				return true;
			}
			return false;
		}
	}
}
