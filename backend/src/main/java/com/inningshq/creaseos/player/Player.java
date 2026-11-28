package com.inningshq.creaseos.player;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "players")
@Getter
@Setter
@NoArgsConstructor
public class Player {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Column(name = "player_code", nullable = false, updatable = false, length = 32)
	private String playerCode;

	@Column(name = "qr_token", nullable = false, updatable = false)
	private UUID qrToken;

	@Column(name = "date_of_birth", nullable = false)
	private LocalDate dateOfBirth;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private Gender gender;

	@Enumerated(EnumType.STRING)
	@Column(name = "batting_style", length = 20)
	private BattingStyle battingStyle;

	@Column(name = "bowling_style", length = 40)
	private String bowlingStyle;

	@Column(name = "wicket_keeper", nullable = false)
	private boolean wicketKeeper;

	@Column(name = "aadhaar_last4", length = 4)
	private String aadhaarLast4;

	@Column(name = "aadhaar_hmac", length = 64)
	private String aadhaarHmac;

	@Enumerated(EnumType.STRING)
	@Column(name = "kyc_status", nullable = false, length = 20)
	private KycStatus kycStatus = KycStatus.PENDING;

	@Column(name = "kyc_reviewed_by")
	private UUID kycReviewedBy;

	@Column(name = "kyc_reviewed_at")
	private Instant kycReviewedAt;

	@Column(name = "kyc_rejection_reason", columnDefinition = "text")
	private String kycRejectionReason;

	@Column(name = "photo_r2_key", length = 512)
	private String photoR2Key;

	@Version
	private long version;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@PrePersist
	void onCreate() {
		createdAt = Instant.now();
		updatedAt = createdAt;
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = Instant.now();
	}
}
