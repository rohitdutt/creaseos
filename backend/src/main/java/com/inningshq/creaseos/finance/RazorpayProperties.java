package com.inningshq.creaseos.finance;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Each association (organization) can have its own Razorpay account, keyed by organization id; "default-account" is the
 * fallback. mode=mock never calls Razorpay (local development and tests); mode=live does. Secrets come from the
 * environment, never from the database.
 */
@ConfigurationProperties("app.razorpay")
public record RazorpayProperties(String mode, Account defaultAccount, Map<String, Account> accounts) {

	public record Account(String keyId, String keySecret, String webhookSecret) {
	}

	public RazorpayProperties {
		mode = mode == null || mode.isBlank() ? "mock" : mode;
		accounts = accounts == null ? Map.of() : accounts;
	}

	public boolean live() {
		return "live".equalsIgnoreCase(mode);
	}

	public Account accountFor(java.util.UUID orgId) {
		Account a = accounts.get(String.valueOf(orgId));
		return a != null ? a : defaultAccount;
	}
}
