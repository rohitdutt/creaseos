package com.inningshq.creaseos.tournament;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "tournament_teams")
@Getter
@Setter
@NoArgsConstructor
public class TournamentTeam {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(name = "tournament_id", nullable = false, updatable = false)
	private UUID tournamentId;

	@Column(name = "representing_org_id", nullable = false, updatable = false)
	private UUID representingOrgId;

	@Column(name = "team_name", nullable = false, updatable = false, length = 150)
	private String teamName;

	@Column(name = "group_name", nullable = false, length = 32)
	private String groupName = "A";
}
