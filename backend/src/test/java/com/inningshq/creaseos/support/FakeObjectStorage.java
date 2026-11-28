package com.inningshq.creaseos.support;

import com.inningshq.creaseos.storage.ObjectStorage;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** In-memory stand-in: a key counts as uploaded once a test calls {@link #markUploaded(String)}. */
@Component
@Profile("test")
public class FakeObjectStorage implements ObjectStorage {

	private final Set<String> uploaded = ConcurrentHashMap.newKeySet();
	private final Set<String> presigned = ConcurrentHashMap.newKeySet();
	public volatile Duration lastTtl;

	public void markUploaded(String key) {
		uploaded.add(key);
	}

	public void markAllPresignedUploaded() {
		uploaded.addAll(presigned);
	}

	@Override
	public PresignedUpload presignPut(String key, String contentType, long contentLength, Duration ttl) {
		presigned.add(key);
		lastTtl = ttl;
		return new PresignedUpload("https://storage.test/" + key + "?sig=put", "PUT", Map.of("Content-Type", contentType));
	}

	@Override
	public String presignGet(String key, Duration ttl) {
		lastTtl = ttl;
		return "https://storage.test/" + key + "?sig=get";
	}

	@Override
	public boolean exists(String key) {
		return uploaded.contains(key);
	}
}
