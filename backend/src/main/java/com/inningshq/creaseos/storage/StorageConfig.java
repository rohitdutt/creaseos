package com.inningshq.creaseos.storage;

import com.inningshq.creaseos.common.ApiException;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;

@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class StorageConfig {

	@Bean
	@ConditionalOnProperty(prefix = "app.storage", name = "bucket")
	ObjectStorage s3ObjectStorage(StorageProperties props) {
		return new S3ObjectStorage(props);
	}

	/** Used when no bucket is configured: the app still starts, document features answer 503. */
	@Bean
	@Profile("!test")
	@ConditionalOnProperty(prefix = "app.storage", name = "bucket", matchIfMissing = true, havingValue = "__unset__")
	ObjectStorage disabledObjectStorage() {
		return new ObjectStorage() {
			private ApiException off() {
				return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_DISABLED",
						"Document storage is not configured");
			}

			@Override
			public PresignedUpload presignPut(String key, String contentType, long contentLength, Duration ttl) {
				throw off();
			}

			@Override
			public String presignGet(String key, Duration ttl) {
				throw off();
			}

			@Override
			public boolean exists(String key) {
				throw off();
			}
		};
	}
}
