package com.inningshq.creaseos.finance;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "finance_settings")
@Getter
@Setter
@NoArgsConstructor
public class FinanceSettings {
	@Id
	@Column(name = "org_id")
	private UUID orgId;

	@Column(name = "gst_rate_bps", nullable = false)
	private int gstRateBps;

	@Column(name = "gst_inclusive", nullable = false)
	private boolean gstInclusive;

	@Column(name = "tds_rate_bps", nullable = false)
	private int tdsRateBps = 1000;

	@Column(name = "tds_no_pan_rate_bps", nullable = false)
	private int tdsNoPanRateBps = 2000;

	@Column(name = "tds_threshold_paise", nullable = false)
	private long tdsThresholdPaise = 3_000_000L;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt = Instant.now();

}
