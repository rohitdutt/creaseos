package com.inningshq.creaseos.storage;

import java.time.Duration;
import java.util.Map;

/** Private object storage (Cloudflare R2 / S3 / MinIO). Objects are only ever reached through short-lived presigned URLs. */
public interface ObjectStorage {

	record PresignedUpload(String url, String method, Map<String, String> headers) {
	}

	PresignedUpload presignPut(String key, String contentType, long contentLength, Duration ttl);

	String presignGet(String key, Duration ttl);

	boolean exists(String key);
}
