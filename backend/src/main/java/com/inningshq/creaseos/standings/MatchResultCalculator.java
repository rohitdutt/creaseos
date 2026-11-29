package com.inningshq.creaseos.standings;

import com.inningshq.creaseos.scoring.Scorecard;
import com.inningshq.creaseos.tournament.Rules;
import java.util.List;
import java.util.UUID;

/**
 * Pure result and points computation from a finished scorecard.
 *
 * Limited overs: more runs wins; the side batting second wins "by N wickets", the side batting first "by N runs".
 * Equal runs is a tie. NRR balls: an all-out innings counts the full quota, otherwise the balls actually bowled.
 *
 * Multi-day: a result needs the last innings to be finished (all out or closed) or the target reached; otherwise it
 * is a draw. Points: outright win gets outright_win; in a draw the first-innings leader gets innings_lead and the
 * other side no_result; a tie gives both the tie points; the loser of an outright result gets loss.
 */
public final class MatchResultCalculator {

	public enum Outcome { WON, TIED, DRAW, NO_RESULT }

	public record TeamLine(UUID teamId, String result, double points, int runsFor, int ballsFaced, int runsAgainst,
			int ballsBowled, int wicketsLost, int wicketsTaken) {
	}

	public record Result(Outcome outcome, UUID winnerTeamId, String summary, TeamLine home, TeamLine away) {
	}

	private MatchResultCalculator() {
	}

	public static Result noResult(UUID homeId, UUID awayId, String reason, Rules.PointsRules pr) {
		return new Result(Outcome.NO_RESULT, null, "No result" + (reason == null || reason.isBlank() ? "" : ": " + reason),
				new TeamLine(homeId, "NO_RESULT", pr.noResult(), 0, 0, 0, 0, 0, 0),
				new TeamLine(awayId, "NO_RESULT", pr.noResult(), 0, 0, 0, 0, 0, 0));
	}

	public static Result compute(Scorecard card, UUID homeId, UUID awayId, String homeName, String awayName,
			boolean limitedOvers, Integer oversPerInnings, int playersPerSide, Rules.PointsRules pr) {
		return limitedOvers ? limited(card, homeId, awayId, homeName, awayName, oversPerInnings, playersPerSide, pr)
				: multiDay(card, homeId, awayId, homeName, awayName, playersPerSide, pr);
	}

	private static Result limited(Scorecard card, UUID homeId, UUID awayId, String homeName, String awayName,
			Integer overs, int playersPerSide, Rules.PointsRules pr) {
		List<Scorecard.Innings> in = card.innings();
		if (in.size() < 2 || overs == null) {
			return noResult(homeId, awayId, "innings incomplete", pr);
		}
		Scorecard.Innings first = in.get(0);
		Scorecard.Innings second = in.get(1);
		int quota = overs * 6;
		UUID firstTeam = first.battingTeamId();
		UUID secondTeam = second.battingTeamId();
		int firstBalls = first.allOut() ? quota : first.legalBalls();
		int secondBalls = second.allOut() ? quota : second.legalBalls();
		boolean secondWon = second.runs() > first.runs();
		boolean tied = second.runs() == first.runs();
		UUID winner = tied ? null : secondWon ? secondTeam : firstTeam;
		String summary;
		if (tied) {
			summary = "Match tied";
		} else if (secondWon) {
			int wicketsLeft = playersPerSide - 1 - second.wickets();
			summary = name(secondTeam, homeId, homeName, awayName) + " won by " + wicketsLeft + " wicket"
					+ (wicketsLeft == 1 ? "" : "s");
		} else {
			int margin = first.runs() - second.runs();
			summary = name(firstTeam, homeId, homeName, awayName) + " won by " + margin + " run" + (margin == 1 ? "" : "s");
		}
		TeamLine f = line(firstTeam, winner, tied, pr, first.runs(), firstBalls, second.runs(), secondBalls,
				first.wickets(), second.wickets());
		TeamLine s = line(secondTeam, winner, tied, pr, second.runs(), secondBalls, first.runs(), firstBalls,
				second.wickets(), first.wickets());
		return ordered(tied ? Outcome.TIED : Outcome.WON, winner, summary, f, s, homeId);
	}

	private static TeamLine line(UUID team, UUID winner, boolean tied, Rules.PointsRules pr, int rf, int bf, int ra,
			int bb, int wl, int wt) {
		String res = tied ? "TIED" : team.equals(winner) ? "WON" : "LOST";
		double pts = tied ? pr.tie() : team.equals(winner) ? pr.win() : pr.loss();
		return new TeamLine(team, res, pts, rf, bf, ra, bb, wl, wt);
	}

	private static Result multiDay(Scorecard card, UUID homeId, UUID awayId, String homeName, String awayName,
			int playersPerSide, Rules.PointsRules pr) {
		List<Scorecard.Innings> in = card.innings();
		if (in.isEmpty()) {
			return noResult(homeId, awayId, "no play", pr);
		}
		int homeRuns = card.teamTotals().getOrDefault(homeId, 0);
		int awayRuns = card.teamTotals().getOrDefault(awayId, 0);
		int homeWkts = wickets(in, homeId);
		int awayWkts = wickets(in, awayId);
		Scorecard.Innings last = in.get(in.size() - 1);
		UUID lastBat = last.battingTeamId();
		UUID other = lastBat.equals(homeId) ? awayId : homeId;
		int lastTotal = lastBat.equals(homeId) ? homeRuns : awayRuns;
		int otherTotal = lastBat.equals(homeId) ? awayRuns : homeRuns;
		boolean finished = in.size() >= 3 && (last.allOut() || last.closed());
		boolean chased = in.size() >= 3 && lastTotal > otherTotal;
		UUID winner = null;
		Outcome outcome = Outcome.DRAW;
		String summary = "Match drawn";
		if (chased) {
			int left = Math.max(0, playersPerSide - 1 - last.wickets());
			winner = lastBat;
			outcome = Outcome.WON;
			summary = nm(lastBat, homeId, homeName, awayName) + " won by " + left + " wicket" + (left == 1 ? "" : "s");
		} else if (finished && lastTotal < otherTotal) {
			winner = other;
			outcome = Outcome.WON;
			int margin = otherTotal - lastTotal;
			summary = nm(other, homeId, homeName, awayName) + " won by "
					+ (in.size() == 3 ? "an innings and " : "") + margin + " run" + (margin == 1 ? "" : "s");
		} else if (finished && lastTotal == otherTotal && in.size() >= 4) {
			outcome = Outcome.TIED;
			summary = "Match tied";
		}
		UUID leader = null;
		if (outcome == Outcome.DRAW && in.size() >= 2) {
			int firstRuns = in.get(0).runs();
			int secondRuns = in.get(1).runs();
			if (firstRuns != secondRuns) {
				leader = firstRuns > secondRuns ? in.get(0).battingTeamId() : in.get(1).battingTeamId();
				summary = "Match drawn, " + nm(leader, homeId, homeName, awayName) + " led on first innings";
			}
		}
		TeamLine h = multiLine(homeId, winner, outcome, leader, pr, homeRuns, awayRuns, homeWkts, awayWkts);
		TeamLine a = multiLine(awayId, winner, outcome, leader, pr, awayRuns, homeRuns, awayWkts, homeWkts);
		return new Result(outcome, winner, summary, h, a);
	}

	private static TeamLine multiLine(UUID team, UUID winner, Outcome outcome, UUID leader, Rules.PointsRules pr,
			int rf, int ra, int wl, int wt) {
		String res;
		double pts;
		switch (outcome) {
			case WON -> {
				res = team.equals(winner) ? "WON" : "LOST";
				pts = team.equals(winner) ? pr.outrightWin() : pr.loss();
			}
			case TIED -> {
				res = "TIED";
				pts = pr.tie();
			}
			default -> {
				res = "DRAW";
				pts = team.equals(leader) ? pr.inningsLead() : pr.noResult();
			}
		}
		return new TeamLine(team, res, pts, rf, 0, ra, 0, wl, wt);
	}

	private static int wickets(List<Scorecard.Innings> in, UUID team) {
		return in.stream().filter(i -> team.equals(i.battingTeamId())).mapToInt(Scorecard.Innings::wickets).sum();
	}

	private static Result ordered(Outcome o, UUID winner, String summary, TeamLine battingFirst, TeamLine battingSecond,
			UUID homeId) {
		TeamLine home = battingFirst.teamId().equals(homeId) ? battingFirst : battingSecond;
		TeamLine away = home == battingFirst ? battingSecond : battingFirst;
		return new Result(o, winner, summary, home, away);
	}

	private static String name(UUID team, UUID homeId, String homeName, String awayName) {
		return nm(team, homeId, homeName, awayName);
	}

	private static String nm(UUID team, UUID homeId, String homeName, String awayName) {
		return team.equals(homeId) ? homeName : awayName;
	}
}
