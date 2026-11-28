package com.inningshq.creaseos.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.storage")
public record StorageProperties(String endpoint, String region, String bucket, String accessKey, String secretKey,
		Boolean pathStyle) {

	public String regionOrDefault() {
		return region == null || region.isBlank() ? "auto" : region;
	}

	public boolean pathStyleOrDefault() {
		return pathStyle == null || pathStyle;
	}
}
