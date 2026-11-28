package com.inningshq.creaseos.roster;

import com.inningshq.creaseos.player.AgeGroup;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "org_rosters")
@Getter
@Setter
@NoArgsConstructor
public class OrgRoster {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "player_id", nullable = false, updatable = false)
	private UUID playerId;

	@Column(name = "member_org_id", nullable = false, updatable = false)
	private UUID memberOrgId;

	@Enumerated(EnumType.STRING)
	@Column(name = "affiliation_tier", nullable = false, updatable = false, length = 20)
	private AffiliationTier affiliationTier;

	@Column(name = "season_id", nullable = false, updatable = false)
	private UUID seasonId;

	@Column(name = "season_label", nullable = false, updatable = false, length = 32)
	private String seasonLabel;

	@Enumerated(EnumType.STRING)
	@Column(name = "age_group", nullable = false, updatable = false, length = 16)
	private AgeGroup ageGroup;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private RosterStatus status = RosterStatus.SUBMITTED;

	@Column(name = "approved_by")
	private UUID approvedBy;

	@Version
	private long version;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@PrePersist
	void onCreate() {
		createdAt = Instant.now();
	}
}
