package com.inningshq.creaseos.auth;

import com.inningshq.creaseos.security.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public final class AuthDtos {

	private AuthDtos() {
	}

	public record RegisterRequest(
			@NotBlank @Pattern(regexp = "^\\+[1-9][0-9]{6,14}$", message = "must be E.164, e.g. +919826000000") String phone,
			@Email @Size(max = 255) String email,
			@NotBlank @Size(min = 8, max = 72) String password,
			@NotBlank @Size(max = 150) String fullName) {
	}

	/** identifier is a phone (E.164) or an email. */
	public record LoginRequest(@NotBlank String identifier, @NotBlank String password) {
	}

	public record RefreshRequest(@NotBlank String refreshToken) {
	}

	public record UserView(UUID id, String phone, String email, String fullName) {
	}

	public record MembershipSummary(UUID orgId, String orgCode, Role role) {
	}

	public record MeResponse(UserView user, List<MembershipSummary> memberships) {
	}
}
