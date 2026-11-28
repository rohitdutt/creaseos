package com.inningshq.creaseos.org;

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
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "organizations")
@Getter
@Setter
@NoArgsConstructor
public class Organization {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(nullable = false, updatable = false, length = 64)
	private String code;

	@Column(nullable = false, length = 200)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(name = "org_type", nullable = false, length = 20)
	private OrgType orgType;

	@Column(name = "parent_org_id")
	private UUID parentOrgId;

	@Column(name = "org_path", nullable = false, length = 1024)
	private String orgPath;

	@Column(nullable = false, length = 100)
	private String city;

	@Column(length = 100)
	private String district;

	@Column(name = "registration_no", length = 100)
	private String registrationNo;

	@Column(name = "logo_r2_key", length = 512)
	private String logoR2Key;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private OrgStatus status = OrgStatus.ACTIVE;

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
