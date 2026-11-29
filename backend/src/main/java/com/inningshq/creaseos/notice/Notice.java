package com.inningshq.creaseos.notice;

import com.inningshq.creaseos.player.AgeGroup;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "notices")
@Getter
@Setter
@NoArgsConstructor
public class Notice {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "org_id", nullable = false, updatable = false)
	private UUID orgId;

	@Column(nullable = false, length = 250)
	private String title;

	@Column(nullable = false, columnDefinition = "text")
	private String body;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private NoticeCategory category;

	@Enumerated(EnumType.STRING)
	@Column(name = "target_age_group", length = 16)
	private AgeGroup targetAgeGroup;

	@Column(name = "event_start")
	private Instant eventStart;

	@Column(name = "event_end")
	private Instant eventEnd;

	@Column(name = "published_by", nullable = false, updatable = false)
	private UUID publishedBy;

	@Column(name = "published_at", nullable = false, updatable = false)
	private Instant publishedAt;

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
		publishedAt = createdAt;
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = Instant.now();
	}
}
