package com.inningshq.creaseos.player;

import com.inningshq.creaseos.common.ApiException;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Keyed hash (HMAC-SHA256 with a server-side pepper) of an Aadhaar number. The same number always yields the same
 * hash, which is what makes duplicate detection possible; a per-row salt would not. The raw number is never stored.
 */
@Component
public class AadhaarHasher {

	private final byte[] pepper;

	public AadhaarHasher(@Value("${app.security.aadhaar-pepper:}") String pepper) {
		this.pepper = pepper.getBytes(StandardCharsets.UTF_8);
	}

	public String hash(String aadhaar) {
		if (pepper.length < 32) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AADHAAR_NOT_CONFIGURED",
					"Aadhaar handling is not configured on this server");
		}
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(pepper, "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(aadhaar.getBytes(StandardCharsets.UTF_8)));
		} catch (java.security.GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
