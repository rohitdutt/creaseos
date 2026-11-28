package com.inningshq.creaseos.player;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "player_documents")
@Getter
@Setter
@NoArgsConstructor
public class PlayerDocument {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "player_id", nullable = false, updatable = false)
	private UUID playerId;

	@Enumerated(EnumType.STRING)
	@Column(name = "doc_type", nullable = false, length = 30)
	private DocType docType;

	@Column(name = "r2_object_key", nullable = false, length = 512)
	private String objectKey;

	@Column(name = "mime_type", nullable = false, length = 100)
	private String mimeType;

	@Column(name = "file_size_bytes", nullable = false)
	private long fileSizeBytes;

	@Column(name = "sha256_checksum", nullable = false, length = 64)
	private String sha256Checksum;

	@Column(nullable = false)
	private boolean verified;

	@Column(name = "uploaded_at", nullable = false, updatable = false)
	private Instant uploadedAt;

	@PrePersist
	void onCreate() {
		uploadedAt = Instant.now();
	}
}
