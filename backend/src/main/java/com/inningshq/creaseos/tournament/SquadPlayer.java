package com.inningshq.creaseos.tournament;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "team_squad_players")
@Getter
@Setter
@NoArgsConstructor
public class SquadPlayer {

	@EmbeddedId
	private SquadPlayerId id;

	@Column(name = "is_captain", nullable = false)
	private boolean captain;

	@Column(name = "is_wk", nullable = false)
	private boolean wicketKeeper;
}
