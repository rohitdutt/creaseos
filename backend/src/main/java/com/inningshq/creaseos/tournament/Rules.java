package com.inningshq.creaseos.tournament;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Rule objects stored as JSON, keyed exactly as in the spec (snake_case). */
public final class Rules {

	private Rules() {
	}

	public record SquadRules(@JsonProperty("players_per_side") int playersPerSide,
			@JsonProperty("max_squad_size") int maxSquadSize,
			@JsonProperty("max_overs_per_bowler") int maxOversPerBowler,
			@JsonProperty("enforce_age_cutoff") boolean enforceAgeCutoff) {

		public static SquadRules defaults() {
			return new SquadRules(11, 16, 4, true);
		}
	}

	public record PointsRules(double win, double tie, @JsonProperty("no_result") double noResult, double loss,
			@JsonProperty("innings_lead") double inningsLead, @JsonProperty("outright_win") double outrightWin,
			@JsonProperty("bonus_point") double bonusPoint) {

		public static PointsRules defaults() {
			return new PointsRules(2, 1, 1, 0, 3, 6, 1);
		}
	}
}
