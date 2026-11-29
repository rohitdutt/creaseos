package com.inningshq.creaseos.finance;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "honorarium_rates")
@Getter
@Setter
@NoArgsConstructor
public class HonorariumRate {
	@EmbeddedId
	private Key id;

	@Column(name = "amount_paise", nullable = false)
	private long amountPaise;

	@Embeddable
	@Getter
	@Setter
	@NoArgsConstructor
	@lombok.EqualsAndHashCode
	public static class Key implements java.io.Serializable {
		@Column(name = "tournament_id")
		private UUID tournamentId;

		@Column(name = "role", length = 30)
		private String role;

		public Key(UUID tournamentId, String role) {
			this.tournamentId = tournamentId;
			this.role = role;
		}
	}

}
