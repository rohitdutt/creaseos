package com.inningshq.creaseos.tournament;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "matches")
@Getter
@Setter
@NoArgsConstructor
public class CricketMatch {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "tournament_id", nullable = false, updatable = false)
	private UUID tournamentId;

	@Column(name = "home_team_id", nullable = false, updatable = false)
	private UUID homeTeamId;

	@Column(name = "away_team_id", nullable = false, updatable = false)
	private UUID awayTeamId;

	@Column(name = "venue_id")
	private UUID venueId;

	@Column(name = "scheduled_start", nullable = false)
	private Instant scheduledStart;

	@Column(name = "assigned_scorer_id")
	private UUID assignedScorerId;

	@Column(name = "umpire_1_id")
	private UUID umpire1Id;

	@Column(name = "umpire_2_id")
	private UUID umpire2Id;

	@Column(name = "match_referee_id")
	private UUID matchRefereeId;

	@Column(name = "toss_winner_team_id")
	private UUID tossWinnerTeamId;

	@Enumerated(EnumType.STRING)
	@Column(name = "toss_decision", length = 10)
	private TossDecision tossDecision;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private MatchStatus status = MatchStatus.SCHEDULED;

	@Column(name = "result_summary", columnDefinition = "text")
	private String resultSummary;

	@Column(name = "winner_team_id")
	private UUID winnerTeamId;

	@Column(name = "points_home", nullable = false, precision = 4, scale = 1)
	private BigDecimal pointsHome = BigDecimal.ZERO;

	@Column(name = "points_away", nullable = false, precision = 4, scale = 1)
	private BigDecimal pointsAway = BigDecimal.ZERO;

	@Column(name = "locked_by")
	private UUID lockedBy;

	@Column(name = "locked_at")
	private Instant lockedAt;

	@Version
	private long version;
}
