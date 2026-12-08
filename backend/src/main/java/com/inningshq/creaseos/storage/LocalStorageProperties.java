package com.inningshq.creaseos.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the local-disk object store. dir defaults to /data/uploads. signingSecret falls back to the JWT secret.
 * publicBaseUrl is prefixed to presigned URLs; leave empty for same-origin relative URLs (the portal and API share a host).
 */
@ConfigurationProperties("app.storage.local")
public record LocalStorageProperties(String dir, String signingSecret, String publicBaseUrl) {

	public String dirOrDefault() {
		return dir == null || dir.isBlank() ? "/data/uploads" : dir;
	}

	public String baseUrlOrEmpty() {
		if (publicBaseUrl == null || publicBaseUrl.isBlank()) {
			return "";
		}
		return publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
	}
}
