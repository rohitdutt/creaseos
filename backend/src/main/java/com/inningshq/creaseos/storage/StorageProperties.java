package com.inningshq.creaseos.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * type is "local", "s3" or blank/"auto" (s3 when bucket, access key and secret key are all set, otherwise local disk).
 */
@ConfigurationProperties("app.storage")
public record StorageProperties(String type, String endpoint, String region, String bucket, String accessKey,
		String secretKey, Boolean pathStyle) {

	public enum Type {
		LOCAL, S3
	}

	public String regionOrDefault() {
		return region == null || region.isBlank() ? "auto" : region;
	}

	public boolean pathStyleOrDefault() {
		return pathStyle == null || pathStyle;
	}

	public boolean hasS3Credentials() {
		return notBlank(bucket) && notBlank(accessKey) && notBlank(secretKey);
	}

	/** Resolves the effective backend. Throws for an unknown type or for "s3" without credentials. */
	public Type resolveType() {
		String t = type == null ? "" : type.trim().toLowerCase();
		return switch (t) {
			case "", "auto" -> hasS3Credentials() ? Type.S3 : Type.LOCAL;
			case "local" -> Type.LOCAL;
			case "s3" -> {
				if (!hasS3Credentials()) {
					throw new IllegalStateException(
							"app.storage.type=s3 needs APP_STORAGE_BUCKET, APP_STORAGE_ACCESS_KEY and APP_STORAGE_SECRET_KEY");
				}
				yield Type.S3;
			}
			default -> throw new IllegalStateException("app.storage.type must be local, s3 or auto, got: " + type);
		};
	}

	private static boolean notBlank(String s) {
		return s != null && !s.isBlank();
	}
}
