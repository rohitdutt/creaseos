package com.inningshq.creaseos.finance;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "ledger_journals")
@Getter
@Setter
@NoArgsConstructor
public class LedgerJournal {
	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "org_id", nullable = false, updatable = false)
	private UUID orgId;

	@Column(name = "idempotency_key", nullable = false, updatable = false, length = 160)
	private String idempotencyKey;

	@Column(nullable = false, updatable = false, length = 30)
	private String kind;

	@Column(name = "txn_id", updatable = false)
	private UUID txnId;

	@Column(name = "reverses_journal_id", updatable = false)
	private UUID reversesJournalId;

	@Column(updatable = false)
	private String memo;

	@Column(name = "posted_by", updatable = false)
	private UUID postedBy;

	@Column(name = "posted_at", nullable = false, updatable = false)
	private Instant postedAt;

	@PrePersist
	void onCreate() {
		postedAt = Instant.now();
	}

}
