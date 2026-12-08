package com.inningshq.creaseos.storage;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.HexFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Picks the document store: S3/R2/MinIO when app.storage.type=s3 (or auto with a bucket and both keys), otherwise
 * local disk under app.storage.local.dir. Tests (profile "test") use FakeObjectStorage instead.
 */
@Configuration
@EnableConfigurationProperties({StorageProperties.class, LocalStorageProperties.class})
public class StorageConfig {

	private static final Logger log = LoggerFactory.getLogger(StorageConfig.class);

	@Bean
	@Profile("!test")
	ObjectStorage objectStorage(StorageProperties props, LocalStorageProperties local,
			@Value("${app.security.jwt.secret:}") String jwtSecret) {
		return create(props, local, jwtSecret, Clock.systemUTC());
	}

	static ObjectStorage create(StorageProperties props, LocalStorageProperties local, String jwtSecret, Clock clock) {
		if (props.resolveType() == StorageProperties.Type.S3) {
			log.info("Document storage: S3-compatible bucket '{}'", props.bucket());
			return new S3ObjectStorage(props);
		}
		String secret = local.signingSecret() != null && !local.signingSecret().isBlank() ? local.signingSecret()
				: jwtSecret;
		if (secret == null || secret.isBlank()) {
			byte[] random = new byte[32];
			new SecureRandom().nextBytes(random);
			secret = HexFormat.of().formatHex(random);
			log.warn("No signing secret for local storage; using a random one, so upload links die on restart");
		}
		log.info("Document storage: local disk at {}", Path.of(local.dirOrDefault()).toAbsolutePath());
		return new LocalObjectStorage(Path.of(local.dirOrDefault()), secret, local.baseUrlOrEmpty(), clock);
	}
}
