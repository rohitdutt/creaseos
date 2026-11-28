package com.inningshq.creaseos.tournament;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@EqualsAndHashCode
public class SquadPlayerId implements Serializable {

	@Column(name = "tournament_team_id")
	private UUID teamId;

	@Column(name = "player_id")
	private UUID playerId;

	public SquadPlayerId(UUID teamId, UUID playerId) {
		this.teamId = teamId;
		this.playerId = playerId;
	}
}
