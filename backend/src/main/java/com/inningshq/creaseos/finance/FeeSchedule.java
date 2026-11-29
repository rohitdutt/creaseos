package com.inningshq.creaseos.finance;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "fee_schedules")
@Getter
@Setter
@NoArgsConstructor
public class FeeSchedule {
	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "org_id", nullable = false, updatable = false)
	private UUID orgId;

	@Enumerated(EnumType.STRING)
	@Column(name = "txn_type", nullable = false, updatable = false, length = 30)
	private TxnType txnType;

	@Column(name = "tournament_id", updatable = false)
	private UUID tournamentId;

	@Column(name = "amount_paise", nullable = false)
	private long amountPaise;

	@Column(nullable = false)
	private boolean active = true;

}
