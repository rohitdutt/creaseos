package com.inningshq.creaseos.scoring;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

/** Immutable once written. Corrections are new UNDO events that point at the event they cancel. */
@Entity
@Table(name = "ball_events")
@Getter
@Setter
@NoArgsConstructor
public class BallEvent {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "match_id", nullable = false, updatable = false)
	private UUID matchId;

	@Column(name = "client_event_uuid", nullable = false, updatable = false)
	private UUID clientEventUuid;

	@Column(name = "seq_no", nullable = false, updatable = false)
	private int seqNo;

	@Enumerated(EnumType.STRING)
	@Column(name = "event_type", nullable = false, updatable = false, length = 20)
	private BallEventType eventType = BallEventType.DELIVERY;

	@Column(name = "target_event_uuid", updatable = false)
	private UUID targetEventUuid;

	@Column(name = "innings_no", nullable = false, updatable = false)
	private short inningsNo;

	@Column(name = "over_no", nullable = false, updatable = false)
	private int overNo;

	@Column(name = "ball_no", nullable = false, updatable = false)
	private int ballNo;

	@Column(name = "batting_team_id", updatable = false)
	private UUID battingTeamId;

	@Column(name = "striker_id", updatable = false)
	private UUID strikerId;

	@Column(name = "non_striker_id", updatable = false)
	private UUID nonStrikerId;

	@Column(name = "bowler_id", updatable = false)
	private UUID bowlerId;

	@Column(name = "runs_off_bat", nullable = false, updatable = false)
	private short runsOffBat;

	@Enumerated(EnumType.STRING)
	@Column(name = "extra_type", updatable = false, length = 16)
	private ExtraType extraType;

	@Column(name = "extra_runs", nullable = false, updatable = false)
	private short extraRuns;

	@Column(name = "is_wicket", nullable = false, updatable = false)
	private boolean wicket;

	@Enumerated(EnumType.STRING)
	@Column(name = "wicket_type", updatable = false, length = 30)
	private WicketType wicketType;

	@Column(name = "dismissed_player_id", updatable = false)
	private UUID dismissedPlayerId;

	@Column(name = "fielder_id", updatable = false)
	private UUID fielderId;

	@Column(name = "wagon_x", updatable = false)
	private Short wagonX;

	@Column(name = "wagon_y", updatable = false)
	private Short wagonY;

	@Column(name = "recorded_at_client", nullable = false, updatable = false)
	private Instant recordedAtClient;

	@Column(name = "ingested_at", nullable = false, updatable = false)
	private Instant ingestedAt;

	@PrePersist
	void onCreate() {
		ingestedAt = Instant.now();
	}
}
