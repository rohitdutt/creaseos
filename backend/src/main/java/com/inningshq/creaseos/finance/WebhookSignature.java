package com.inningshq.creaseos.finance;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class WebhookSignature {

	private WebhookSignature() {
	}

	public static String sign(byte[] body, String secret) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(body));
		} catch (java.security.GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Constant-time comparison. */
	public static boolean valid(byte[] body, String header, String secret) {
		if (header == null || secret == null || secret.isBlank()) {
			return false;
		}
		return MessageDigest.isEqual(sign(body, secret).getBytes(StandardCharsets.UTF_8),
				header.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
	}
}
