package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;

import com.inningshq.creaseos.storage.S3ObjectStorage;
import com.inningshq.creaseos.storage.StorageProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Presigning is computed locally, so the real S3 adapter can be checked without a server. */
class S3ObjectStorageTests {

	@Test
	void presignedUrlsExpireAfterFifteenMinutesAndAreScopedToTheKey() {
		var storage = new S3ObjectStorage(new StorageProperties("s3", "https://r2.example.test", "auto", "kyc-private",
				"test-access", "test-secret-test-secret", true));
		String get = storage.presignGet("players/p1/doc1", Duration.ofMinutes(15));
		assertThat(get).startsWith("https://r2.example.test/kyc-private/players/p1/doc1?").contains("X-Amz-Expires=900")
				.contains("X-Amz-Signature=");
		var put = storage.presignPut("players/p1/doc2", "image/png", 1234, Duration.ofMinutes(15));
		assertThat(put.method()).isEqualTo("PUT");
		assertThat(put.url()).contains("X-Amz-Expires=900").contains("content-length");
	}
}
