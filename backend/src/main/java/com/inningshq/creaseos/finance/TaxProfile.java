package com.inningshq.creaseos.finance;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "payee_tax_profiles")
@Getter
@Setter
@NoArgsConstructor
public class TaxProfile {
	@Id
	@Column(name = "user_id")
	private UUID userId;

	@Column(nullable = false, length = 10)
	private String pan;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt = Instant.now();

}
