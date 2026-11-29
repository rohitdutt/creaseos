package com.inningshq.creaseos.scoring;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "match_scorecards")
@Getter
@Setter
@NoArgsConstructor
public class MatchScorecard {

	@Id
	@Column(name = "match_id")
	private UUID matchId;

	@Column(name = "last_seq_no", nullable = false)
	private int lastSeqNo;

	@JdbcTypeCode(SqlTypes.LONGVARCHAR)
	@Column(name = "scorecard_json", nullable = false, columnDefinition = "json")
	private String scorecardJson;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;
}
