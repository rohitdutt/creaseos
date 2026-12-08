package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.storage.LocalObjectStorage;
import com.inningshq.creaseos.storage.LocalStorageProperties;
import com.inningshq.creaseos.storage.S3ObjectStorage;
import com.inningshq.creaseos.storage.StorageProperties;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalObjectStorageTests {

	@TempDir
	Path dir;

	private static final Clock NOW = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC);

	private LocalObjectStorage storage(Clock clock) {
		return new LocalObjectStorage(dir, "test-secret", "", clock);
	}

	private static Map<String, String> query(String url) {
		var m = new java.util.HashMap<String, String>();
		for (String kv : URI.create(url).getRawQuery().split("&")) {
			String[] p = kv.split("=", 2);
			m.put(p[0], java.net.URLDecoder.decode(p[1], StandardCharsets.UTF_8));
		}
		return m;
	}

	private static void upload(LocalObjectStorage s, String key, byte[] body, String contentType) {
		var up = s.presignPut(key, "image/png", body.length, Duration.ofMinutes(15));
		var q = query(up.url());
		s.put(key, Long.parseLong(q.get("exp")), q.get("ct"), Long.parseLong(q.get("len")), q.get("sig"), contentType,
				new ByteArrayInputStream(body));
	}

	@Test
	void uploadThenSignedDownloadRoundTrips() throws Exception {
		var s = storage(NOW);
		assertThat(s.exists("players/p1/doc1")).isFalse();
		upload(s, "players/p1/doc1", "hello".getBytes(StandardCharsets.UTF_8), "image/png");
		assertThat(s.exists("players/p1/doc1")).isTrue();

		var q = query(s.presignGet("players/p1/doc1", Duration.ofMinutes(15)));
		Path file = s.pathFor("players/p1/doc1", Long.parseLong(q.get("exp")), q.get("sig"));
		assertThat(Files.readString(file)).isEqualTo("hello");
	}

	@Test
	void urlsAreRelativeToTheApiAndExpireAfterTheTtl() {
		var s = storage(NOW);
		String get = s.presignGet("players/p1/doc1", Duration.ofMinutes(15));
		assertThat(get).startsWith("/api/v1/storage/local/players/p1/doc1?exp=");
		long exp = Long.parseLong(query(get).get("exp"));
		assertThat(exp).isEqualTo(NOW.instant().plusSeconds(900).getEpochSecond());

		var later = storage(Clock.fixed(NOW.instant().plusSeconds(901), ZoneOffset.UTC));
		assertThatThrownBy(() -> later.pathFor("players/p1/doc1", exp, query(get).get("sig")))
				.isInstanceOf(ApiException.class);
	}

	@Test
	void tamperedSignatureOrKeyIsRejected() {
		var s = storage(NOW);
		var q = query(s.presignGet("players/p1/doc1", Duration.ofMinutes(15)));
		long exp = Long.parseLong(q.get("exp"));
		assertThatThrownBy(() -> s.pathFor("players/p1/doc1", exp, q.get("sig") + "x")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> s.pathFor("players/p2/doc1", exp, q.get("sig"))).isInstanceOf(ApiException.class);
		// A GET signature cannot be replayed as an upload.
		assertThatThrownBy(() -> s.put("players/p1/doc1", exp, "image/png", 0, q.get("sig"), "image/png",
				new ByteArrayInputStream(new byte[0]))).isInstanceOf(ApiException.class);
	}

	@Test
	void uploadMustMatchSignedLengthAndContentType() {
		var s = storage(NOW);
		var up = s.presignPut("players/p1/doc1", "image/png", 3, Duration.ofMinutes(15));
		var q = query(up.url());
		long exp = Long.parseLong(q.get("exp"));
		assertThatThrownBy(() -> s.put("players/p1/doc1", exp, "image/png", 3, q.get("sig"), "image/png",
				new ByteArrayInputStream(new byte[10]))).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> s.put("players/p1/doc1", exp, "image/png", 3, q.get("sig"), "text/html",
				new ByteArrayInputStream(new byte[3]))).isInstanceOf(ApiException.class);
		assertThat(s.exists("players/p1/doc1")).isFalse();
	}

	@Test
	void pathTraversalKeysAreRejected() {
		var s = storage(NOW);
		assertThatThrownBy(() -> s.presignGet("../etc/passwd", Duration.ofMinutes(1))).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> s.exists("players/../../x")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> s.exists("/etc/passwd")).isInstanceOf(ApiException.class);
	}

	@Test
	void typeSelectionPrefersS3OnlyWithAllCredentials() {
		assertThat(props("", null, null, null).resolveType()).isEqualTo(StorageProperties.Type.LOCAL);
		assertThat(props("auto", "creaseos-docs", "", "").resolveType()).isEqualTo(StorageProperties.Type.LOCAL);
		assertThat(props(null, "b", "k", "").resolveType()).isEqualTo(StorageProperties.Type.LOCAL);
		assertThat(props("auto", "b", "k", "s").resolveType()).isEqualTo(StorageProperties.Type.S3);
		assertThat(props("local", "b", "k", "s").resolveType()).isEqualTo(StorageProperties.Type.LOCAL);
		assertThat(props("s3", "b", "k", "s").resolveType()).isEqualTo(StorageProperties.Type.S3);
		assertThatThrownBy(() -> props("s3", "b", "", "").resolveType()).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> props("floppy", null, null, null).resolveType()).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void configBuildsLocalWhenKeysAreBlankAndS3WhenSet() throws Exception {
		var create = com.inningshq.creaseos.storage.StorageConfig.class.getDeclaredMethod("create", StorageProperties.class,
				LocalStorageProperties.class, String.class, Clock.class);
		create.setAccessible(true);
		var local = new LocalStorageProperties(dir.resolve("up").toString(), null, null);
		assertThat(create.invoke(null, props("", "creaseos-docs", "", ""), local, "jwt-secret", NOW))
				.isInstanceOf(LocalObjectStorage.class);
		assertThat(Files.isDirectory(dir.resolve("up"))).isTrue();
		var s3 = new StorageProperties("auto", "https://r2.example.test", "auto", "b", "k", "s-s-s-s-s-s-s-s", true);
		assertThat(create.invoke(null, s3, local, "jwt-secret", NOW)).isInstanceOf(S3ObjectStorage.class);
	}

	private static StorageProperties props(String type, String bucket, String key, String secret) {
		return new StorageProperties(type, null, "auto", bucket, key, secret, true);
	}
}
