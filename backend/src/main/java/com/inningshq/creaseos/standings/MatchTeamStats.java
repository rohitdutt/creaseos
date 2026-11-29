package com.inningshq.creaseos.standings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "match_team_stats")
@Getter
@Setter
@NoArgsConstructor
public class MatchTeamStats {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "match_id", nullable = false, updatable = false)
	private UUID matchId;

	@Column(name = "team_id", nullable = false, updatable = false)
	private UUID teamId;

	@Column(nullable = false, length = 10)
	private String result;

	@Column(nullable = false, precision = 4, scale = 1)
	private BigDecimal points = BigDecimal.ZERO;

	@Column(name = "runs_for", nullable = false)
	private int runsFor;

	@Column(name = "balls_faced", nullable = false)
	private int ballsFaced;

	@Column(name = "runs_against", nullable = false)
	private int runsAgainst;

	@Column(name = "balls_bowled", nullable = false)
	private int ballsBowled;

	@Column(name = "wickets_lost", nullable = false)
	private int wicketsLost;

	@Column(name = "wickets_taken", nullable = false)
	private int wicketsTaken;
}
