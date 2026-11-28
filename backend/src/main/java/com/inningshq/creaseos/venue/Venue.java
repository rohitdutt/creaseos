package com.inningshq.creaseos.venue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "venues")
@Getter
@Setter
@NoArgsConstructor
public class Venue {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "owner_org_id", nullable = false, updatable = false)
	private UUID ownerOrgId;

	@Column(nullable = false, length = 200)
	private String name;

	@Column(nullable = false, length = 1000)
	private String address;

	@Column(nullable = false, length = 100)
	private String city;

	@Column(precision = 9, scale = 6)
	private BigDecimal latitude;

	@Column(precision = 9, scale = 6)
	private BigDecimal longitude;

	@Enumerated(EnumType.STRING)
	@Column(name = "pitch_type", length = 20)
	private PitchType pitchType;

	@Column(name = "is_active", nullable = false)
	private boolean active = true;
}
