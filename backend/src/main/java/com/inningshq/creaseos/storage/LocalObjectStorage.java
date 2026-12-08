package com.inningshq.creaseos.storage;

import com.inningshq.creaseos.common.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;

/**
 * Local-disk object store for hosts without an S3/R2 bucket. "Presigned" URLs point back at this API
 * ({@code /api/v1/storage/local/**}) and carry an expiry and an HMAC-SHA256 signature over method, key, expiry and
 * (for uploads) content type and length, so they behave like the S3 ones: short-lived, scoped to one key.
 */
public class LocalObjectStorage implements ObjectStorage {

	public static final String URL_PREFIX = "/api/v1/storage/local/";

	private final Path root;
	private final byte[] secret;
	private final String baseUrl;
	private final Clock clock;

	public LocalObjectStorage(Path root, String signingSecret, String baseUrl, Clock clock) {
		if (signingSecret == null || signingSecret.isBlank()) {
			throw new IllegalArgumentException("A signing secret is required for local storage");
		}
		this.root = root.toAbsolutePath().normalize();
		this.secret = signingSecret.getBytes(StandardCharsets.UTF_8);
		this.baseUrl = baseUrl == null ? "" : baseUrl;
		this.clock = clock;
		try {
			Files.createDirectories(this.root);
		} catch (IOException e) {
			throw new UncheckedIOException("Cannot create local storage directory " + this.root, e);
		}
	}

	@Override
	public PresignedUpload presignPut(String key, String contentType, long contentLength, Duration ttl) {
		resolve(key);
		long exp = clock.instant().plus(ttl).getEpochSecond();
		String sig = sign("PUT", key, exp, contentType, contentLength);
		String url = baseUrl + URL_PREFIX + key + "?exp=" + exp + "&len=" + contentLength + "&ct="
				+ URLEncoder.encode(contentType, StandardCharsets.UTF_8) + "&sig=" + sig;
		return new PresignedUpload(url, "PUT", Map.of("Content-Type", contentType));
	}

	@Override
	public String presignGet(String key, Duration ttl) {
		resolve(key);
		long exp = clock.instant().plus(ttl).getEpochSecond();
		return baseUrl + URL_PREFIX + key + "?exp=" + exp + "&sig=" + sign("GET", key, exp, "", 0);
	}

	@Override
	public boolean exists(String key) {
		return Files.isRegularFile(resolve(key));
	}

	/** Verifies a signed upload request and stores the body; the body must be exactly the signed length. */
	public void put(String key, long exp, String contentType, long contentLength, String sig, String actualContentType,
			InputStream body) {
		verify("PUT", key, exp, contentType, contentLength, sig);
		if (actualContentType == null || !actualContentType.trim().equalsIgnoreCase(contentType)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "STORAGE_CONTENT_TYPE", "Content-Type does not match the upload");
		}
		Path target = resolve(key);
		Path tmp = null;
		try {
			Files.createDirectories(target.getParent());
			tmp = Files.createTempFile(target.getParent(), ".upload-", ".tmp");
			long written = 0;
			byte[] buf = new byte[8192];
			try (InputStream in = body; var out = Files.newOutputStream(tmp)) {
				int n;
				// Stop one byte past the signed length so an oversized body is rejected without storing it all.
				while (written <= contentLength && (n = in.read(buf, 0, (int) Math.min(buf.length, contentLength + 1 - written))) > 0) {
					out.write(buf, 0, n);
					written += n;
				}
			}
			if (written != contentLength) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "STORAGE_LENGTH_MISMATCH",
						"Upload size does not match the declared size");
			}
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			tmp = null;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} finally {
			if (tmp != null) {
				try {
					Files.deleteIfExists(tmp);
				} catch (IOException ignored) {
					// best effort cleanup
				}
			}
		}
	}

	public Path pathFor(String key, long exp, String sig) {
		verify("GET", key, exp, "", 0, sig);
		Path p = resolve(key);
		if (!Files.isRegularFile(p)) {
			throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "No such object");
		}
		return p;
	}

	private void verify(String method, String key, long exp, String contentType, long contentLength, String sig) {
		resolve(key);
		if (sig == null || exp < clock.instant().getEpochSecond()) {
			throw new ApiException(HttpStatus.FORBIDDEN, "STORAGE_URL_EXPIRED", "The link has expired or is invalid");
		}
		byte[] expected = sign(method, key, exp, contentType, contentLength).getBytes(StandardCharsets.UTF_8);
		if (!MessageDigest.isEqual(expected, sig.getBytes(StandardCharsets.UTF_8))) {
			throw new ApiException(HttpStatus.FORBIDDEN, "STORAGE_URL_EXPIRED", "The link has expired or is invalid");
		}
	}

	private String sign(String method, String key, long exp, String contentType, long contentLength) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret, "HmacSHA256"));
			String payload = method + "\n" + key + "\n" + exp + "\n" + contentType + "\n" + contentLength;
			return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Maps a key to a file under the root, rejecting anything that would escape it. */
	Path resolve(String key) {
		if (key == null || key.isBlank() || key.indexOf('\0') >= 0 || key.indexOf('\\') >= 0) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "STORAGE_BAD_KEY", "Invalid object key");
		}
		Path p = root.resolve(key).normalize();
		if (!p.startsWith(root) || p.equals(root)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "STORAGE_BAD_KEY", "Invalid object key");
		}
		return p;
	}
}
