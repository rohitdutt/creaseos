package com.inningshq.creaseos.scoring;

import com.inningshq.creaseos.tournament.MatchStatus;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The read model stored in match_scorecards.scorecard_json and served to fans. */
public record Scorecard(UUID matchId, MatchStatus status, String format, Integer oversPerInnings, int lastSeqNo,
		boolean matchEnded, List<Innings> innings, Map<UUID, Integer> teamTotals, Map<UUID, Integer> leadByTeam,
		Live live, List<String> warnings) {

	public record Innings(int inningsNo, UUID battingTeamId, String battingTeam, int runs, int wickets, int legalBalls,
			String overs, double runRate, Extras extras, List<Batter> batting, List<Bowler> bowling,
			List<FallOfWicket> fallOfWickets, Partnership partnership, boolean closed, boolean allOut, Chase chase) {
	}

	public record Extras(int wides, int noBalls, int byes, int legByes, int penalty, int total) {
	}

	public record Batter(UUID playerId, String name, int runs, int balls, int fours, int sixes, boolean out,
			String howOut, UUID bowlerId, UUID fielderId) {
	}

	public record Bowler(UUID playerId, String name, int legalBalls, String overs, int runs, int wickets, int wides,
			int noBalls, double economy) {
	}

	public record FallOfWicket(int wicketNo, int runs, UUID playerId, String name, String overs) {
	}

	public record Partnership(int runs, int balls) {
	}

	/** Limited-overs second innings only. */
	public record Chase(int target, int runsNeeded, int ballsRemaining, Double requiredRate) {
	}

	public record Live(int inningsNo, UUID strikerId, UUID nonStrikerId, UUID bowlerId, List<String> recentBalls) {
	}
}
