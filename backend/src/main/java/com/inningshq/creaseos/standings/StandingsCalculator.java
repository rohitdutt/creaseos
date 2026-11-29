package com.inningshq.creaseos.standings;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure aggregation of per-match team lines into a table.
 * NRR = runs scored / overs faced - runs conceded / overs bowled, to 4 decimal places (balls / 6 = overs).
 * Multi-day quotient = (runs per wicket for) / (runs per wicket against), null when a side has no wickets yet.
 * Ranking: points, then wins, then NRR (limited overs) or quotient (multi-day). No-result matches add no NRR balls.
 */
public final class StandingsCalculator {

	public record TeamRef(UUID id, String name, String group) {
	}

	public record Line(UUID teamId, String result, BigDecimal points, int runsFor, int ballsFaced, int runsAgainst,
			int ballsBowled, int wicketsLost, int wicketsTaken) {
	}

	public record Row(int rank, UUID teamId, String team, String group, int played, int won, int lost, int tied,
			int drawn, int noResult, BigDecimal points, BigDecimal netRunRate, BigDecimal quotient) {
	}

	private StandingsCalculator() {
	}

	public static List<Row> compute(List<TeamRef> teams, List<Line> lines, boolean limitedOvers) {
		Map<UUID, Acc> acc = new LinkedHashMap<>();
		for (TeamRef t : teams) {
			acc.put(t.id(), new Acc(t));
		}
		for (Line l : lines) {
			Acc a = acc.get(l.teamId());
			if (a != null) {
				a.add(l);
			}
		}
		List<Row> out = new ArrayList<>();
		Map<String, List<Acc>> byGroup = new LinkedHashMap<>();
		acc.values().forEach(a -> byGroup.computeIfAbsent(a.team.group(), k -> new ArrayList<>()).add(a));
		for (var e : byGroup.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
			List<Row> rows = e.getValue().stream().map(a -> a.row(limitedOvers)).sorted(comparator(limitedOvers)).toList();
			for (int i = 0; i < rows.size(); i++) {
				Row r = rows.get(i);
				out.add(new Row(i + 1, r.teamId(), r.team(), r.group(), r.played(), r.won(), r.lost(), r.tied(), r.drawn(),
						r.noResult(), r.points(), r.netRunRate(), r.quotient()));
			}
		}
		return out;
	}

	private static Comparator<Row> comparator(boolean limited) {
		Comparator<Row> byPoints = Comparator.comparing(Row::points).reversed().thenComparing(Comparator.comparingInt(Row::won).reversed());
		Comparator<BigDecimal> desc = Comparator.nullsFirst(Comparator.<BigDecimal>naturalOrder()).reversed();
		return byPoints.thenComparing(limited ? Row::netRunRate : Row::quotient, desc)
				.thenComparing(Row::team);
	}

	private static final class Acc {
		final TeamRef team;
		int played, won, lost, tied, drawn, nr;
		BigDecimal points = BigDecimal.ZERO;
		long runsFor, ballsFaced, runsAgainst, ballsBowled, wicketsLost, wicketsTaken;

		Acc(TeamRef t) {
			this.team = t;
		}

		void add(Line l) {
			played++;
			switch (l.result()) {
				case "WON" -> won++;
				case "LOST" -> lost++;
				case "TIED" -> tied++;
				case "DRAW" -> drawn++;
				default -> nr++;
			}
			points = points.add(l.points());
			if (!"NO_RESULT".equals(l.result())) {
				runsFor += l.runsFor();
				ballsFaced += l.ballsFaced();
				runsAgainst += l.runsAgainst();
				ballsBowled += l.ballsBowled();
				wicketsLost += l.wicketsLost();
				wicketsTaken += l.wicketsTaken();
			}
		}

		static BigDecimal per(long num, long den) {
			return BigDecimal.valueOf(num).divide(BigDecimal.valueOf(den), 12, RoundingMode.HALF_UP);
		}

		Row row(boolean limited) {
			BigDecimal nrr = null;
			BigDecimal quotient = null;
			if (limited) {
				nrr = ballsFaced == 0 || ballsBowled == 0 ? BigDecimal.ZERO.setScale(4)
						: per(runsFor * 6, ballsFaced).subtract(per(runsAgainst * 6, ballsBowled)).setScale(4, RoundingMode.HALF_UP);
			} else if (wicketsLost > 0 && wicketsTaken > 0 && runsAgainst > 0) {
				quotient = per(runsFor * wicketsTaken, wicketsLost * runsAgainst).setScale(4, RoundingMode.HALF_UP);
			}
			return new Row(0, team.id(), team.name(), team.group(), played, won, lost, tied, drawn, nr, points, nrr, quotient);
		}
	}
}
