package com.inningshq.creaseos.finance;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "transactions")
@Getter
@Setter
@NoArgsConstructor
public class FinanceTransaction {
	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "org_id", nullable = false, updatable = false)
	private UUID orgId;

	@Column(name = "payer_user_id", updatable = false)
	private UUID payerUserId;

	@Column(name = "payee_user_id", updatable = false)
	private UUID payeeUserId;

	@Enumerated(EnumType.STRING)
	@Column(name = "txn_type", nullable = false, updatable = false, length = 30)
	private TxnType txnType;

	@Column(name = "tournament_id", updatable = false)
	private UUID tournamentId;

	@Column(name = "match_id", updatable = false)
	private UUID matchId;

	@Column(name = "payee_role", updatable = false, length = 30)
	private String payeeRole;

	@Column(name = "base_paise", nullable = false, updatable = false)
	private long basePaise;

	@Column(name = "gst_paise", nullable = false, updatable = false)
	private long gstPaise;

	@Column(name = "tds_paise", nullable = false, updatable = false)
	private long tdsPaise;

	@Column(name = "amount_paise", nullable = false, updatable = false)
	private long amountPaise;

	@Column(nullable = false, updatable = false, length = 3)
	private String currency = "INR";

	@Column(name = "idempotency_key", nullable = false, updatable = false, length = 128)
	private String idempotencyKey;

	@Column(name = "razorpay_order_id", length = 100)
	private String razorpayOrderId;

	@Column(name = "razorpay_payment_id", length = 100)
	private String razorpayPaymentId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private TxnStatus status = TxnStatus.CREATED;

	@Column(name = "occurred_at", nullable = false, updatable = false)
	private Instant occurredAt;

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
		if (occurredAt == null) {
			occurredAt = createdAt;
		}
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = Instant.now();
	}

}
