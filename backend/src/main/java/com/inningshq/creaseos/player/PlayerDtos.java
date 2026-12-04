package com.inningshq.creaseos.player;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PlayerDtos {

	private PlayerDtos() {
	}

	public record CreatePlayerRequest(
			@NotNull UUID orgId,
			@NotBlank @Size(max = 150) String fullName,
			@NotBlank @Pattern(regexp = "^\\+[1-9][0-9]{6,14}$", message = "must be E.164, e.g. +919826000000") String phone,
			@Email @Size(max = 255) String email,
			@NotNull @Past LocalDate dateOfBirth,
			@NotNull Gender gender,
			BattingStyle battingStyle,
			@Size(max = 40) String bowlingStyle,
			Boolean wicketKeeper,
			@Pattern(regexp = "^[2-9][0-9]{11}$", message = "must be a 12 digit Aadhaar number") String aadhaar) {
	}

	public record PlayerView(UUID id, UUID userId, String playerCode, UUID qrToken, String fullName, String phone,
			LocalDate dateOfBirth, Gender gender, BattingStyle battingStyle, String bowlingStyle, boolean wicketKeeper,
			String aadhaarLast4, KycStatus kycStatus, String kycRejectionReason, List<UUID> orgIds) {
	}

	/** What a ground official sees after scanning a player's QR code. No date of birth or documents. */
	public record QrVerification(String playerCode, String fullName, KycStatus kycStatus, Gender gender,
			boolean wicketKeeper) {
	}

	/** Row of an institution's player list: enough to pick a player, no contact details or documents. */
	public record PlayerListItem(UUID id, String playerCode, String fullName, LocalDate dateOfBirth, Gender gender,
			boolean wicketKeeper, KycStatus kycStatus) {
	}

	public record PresignUploadRequest(@NotNull DocType docType, @NotBlank @Size(max = 100) String mimeType,
			long fileSizeBytes, @NotBlank @Pattern(regexp = "^[0-9a-fA-F]{64}$", message = "SHA-256 hex digest") String sha256) {
	}

	public record PresignUploadResponse(UUID documentId, String uploadUrl, String method,
			java.util.Map<String, String> headers, long expiresInSeconds) {
	}

	public record PresignViewResponse(String url, long expiresInSeconds) {
	}

	public record DocumentView(UUID id, DocType docType, String mimeType, long fileSizeBytes, boolean verified,
			Instant uploadedAt) {
	}

	public record KycRequest(@NotNull KycAction action, @Size(max = 1000) String reason) {
	}
}
