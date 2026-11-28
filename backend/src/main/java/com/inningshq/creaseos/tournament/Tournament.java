package com.inningshq.creaseos.tournament;

import com.inningshq.creaseos.player.AgeGroup;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "tournaments")
@Getter
@Setter
@NoArgsConstructor
public class Tournament {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "host_org_id", nullable = false, updatable = false)
	private UUID hostOrgId;

	@Column(name = "season_id", nullable = false, updatable = false)
	private UUID seasonId;

	@Column(nullable = false, length = 200)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(name = "competition_level", nullable = false, updatable = false, length = 24)
	private CompetitionLevel competitionLevel;

	@Enumerated(EnumType.STRING)
	@Column(name = "age_group", nullable = false, updatable = false, length = 16)
	private AgeGroup ageGroup;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private TournamentFormat format;

	@Enumerated(EnumType.STRING)
	@Column(name = "ball_type", nullable = false, length = 16)
	private BallType ballType = BallType.LEATHER;

	@Column(name = "overs_per_innings")
	private Integer oversPerInnings;

	@Enumerated(EnumType.STRING)
	@Column(name = "kyc_policy", nullable = false, length = 24)
	private KycPolicy kycPolicy = KycPolicy.STRICT_ASSOCIATION_KYC;

	@JdbcTypeCode(SqlTypes.LONGVARCHAR)
	@Column(name = "squad_rules", nullable = false, columnDefinition = "json")
	private String squadRulesJson;

	@JdbcTypeCode(SqlTypes.LONGVARCHAR)
	@Column(name = "points_rules", nullable = false, columnDefinition = "json")
	private String pointsRulesJson;

	@Column(name = "start_date")
	private LocalDate startDate;

	@Column(name = "end_date")
	private LocalDate endDate;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private TournamentStatus status = TournamentStatus.DRAFT;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@PrePersist
	void onCreate() {
		createdAt = Instant.now();
	}

	public Rules.SquadRules squadRules() {
		return Json.read(squadRulesJson, Rules.SquadRules.class);
	}

	public Rules.PointsRules pointsRules() {
		return Json.read(pointsRulesJson, Rules.PointsRules.class);
	}
}
