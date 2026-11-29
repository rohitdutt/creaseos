package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;

import com.inningshq.creaseos.scoring.Scorecard;
import com.inningshq.creaseos.standings.MatchResultCalculator;
import com.inningshq.creaseos.standings.MatchResultCalculator.Outcome;
import com.inningshq.creaseos.standings.StandingsCalculator;
import com.inningshq.creaseos.standings.StandingsCalculator.Line;
import com.inningshq.creaseos.standings.StandingsCalculator.Row;
import com.inningshq.creaseos.standings.StandingsCalculator.TeamRef;
import com.inningshq.creaseos.tournament.MatchStatus;
import com.inningshq.creaseos.tournament.Rules;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StandingsCalculationTests {

	final UUID a = UUID.randomUUID();
	final UUID b = UUID.randomUUID();
	final Rules.PointsRules pr = Rules.PointsRules.defaults();

	Scorecard.Innings inn(int no, UUID team, int runs, int wickets, int balls, boolean allOut, boolean closed) {
		return new Scorecard.Innings(no, team, "t", runs, wickets, balls, balls / 6 + "." + balls % 6, 0, null, List.of(),
				List.of(), List.of(), null, closed, allOut, null);
	}

	Scorecard card(String format, List<Scorecard.Innings> innings) {
		Map<UUID, Integer> totals = new LinkedHashMap<>();
		innings.forEach(i -> totals.merge(i.battingTeamId(), i.runs(), Integer::sum));
		return new Scorecard(UUID.randomUUID(), MatchStatus.COMPLETED, format, 20, 1, true, innings, totals, Map.of(), null, List.of());
	}

	@Test
	void allOutInningsCountsTheFullQuotaForNrr() {
		// 20-over match: A all out for 100 in 15.0 overs, B chases 101 and wins in 18.0 overs with 3 wickets down
		Scorecard c = card("T20", List.of(inn(1, a, 100, 10, 90, true, true), inn(2, b, 101, 3, 108, false, false)));
		var r = MatchResultCalculator.compute(c, a, b, "A", "B", true, 20, 11, pr);
		assertThat(r.outcome()).isEqualTo(Outcome.WON);
		assertThat(r.winnerTeamId()).isEqualTo(b);
		assertThat(r.summary()).isEqualTo("B won by 7 wickets");
		assertThat(r.home().points()).isEqualTo(0);
		assertThat(r.away().points()).isEqualTo(2);
		assertThat(r.home().ballsFaced()).isEqualTo(120); // all out: full 20 overs
		assertThat(r.away().ballsBowled()).isEqualTo(120);
		assertThat(r.away().ballsFaced()).isEqualTo(108);

		List<Row> t = StandingsCalculator.compute(
				List.of(new TeamRef(a, "A", "A"), new TeamRef(b, "B", "A")),
				List.of(line(r.home()), line(r.away())), true);
		// B: 101/18 - 100/20 = 5.6111 - 5.0 = 0.6111 ; A: 100/20 - 101/18 = -0.6111
		assertThat(t.get(0).team()).isEqualTo("B");
		assertThat(t.get(0).netRunRate()).isEqualByComparingTo("0.6111");
		assertThat(t.get(1).netRunRate()).isEqualByComparingTo("-0.6111");
		assertThat(t.get(0).rank()).isEqualTo(1);
	}

	@Test
	void tieAndNoResultAndRunMargin() {
		var tie = MatchResultCalculator.compute(card("T20", List.of(inn(1, a, 120, 5, 120, false, true), inn(2, b, 120, 7, 120, false, true))),
				a, b, "A", "B", true, 20, 11, pr);
		assertThat(tie.outcome()).isEqualTo(Outcome.TIED);
		assertThat(tie.home().points()).isEqualTo(1);
		var win = MatchResultCalculator.compute(card("T20", List.of(inn(1, a, 150, 5, 120, false, true), inn(2, b, 140, 9, 120, false, true))),
				a, b, "A", "B", true, 20, 11, pr);
		assertThat(win.summary()).isEqualTo("A won by 10 runs");
		var nr = MatchResultCalculator.noResult(a, b, "rain", pr);
		assertThat(nr.summary()).isEqualTo("No result: rain");
		assertThat(nr.home().points()).isEqualTo(1);
		// a no-result match counts as played but adds no NRR balls
		List<Row> t = StandingsCalculator.compute(List.of(new TeamRef(a, "A", "A"), new TeamRef(b, "B", "A")),
				List.of(line(nr.home()), line(nr.away())), true);
		assertThat(t.get(0).played()).isEqualTo(1);
		assertThat(t.get(0).noResult()).isEqualTo(1);
		assertThat(t.get(0).netRunRate()).isEqualByComparingTo("0");
	}

	@Test
	void multiDayOutrightWinDrawLeadAndQuotient() {
		// A 300, B 200, A 150 declared (closed), B all out 100 -> A wins by 150 runs (A total 450, B 300)
		Scorecard win = card("MULTI_DAY_2", List.of(inn(1, a, 300, 8, 0, false, true), inn(2, b, 200, 10, 0, true, true),
				inn(3, a, 150, 4, 0, false, true), inn(4, b, 100, 10, 0, true, true)));
		var r = MatchResultCalculator.compute(win, a, b, "A", "B", false, null, 11, pr);
		assertThat(r.outcome()).isEqualTo(Outcome.WON);
		assertThat(r.winnerTeamId()).isEqualTo(a);
		assertThat(r.summary()).isEqualTo("A won by 150 runs");
		assertThat(r.home().points()).isEqualTo(6);
		assertThat(r.away().points()).isEqualTo(0);

		// draw after two innings: first-innings leader A gets innings_lead, B gets the no_result point
		Scorecard draw = card("MULTI_DAY_2", List.of(inn(1, a, 300, 8, 0, false, true), inn(2, b, 200, 6, 0, false, false)));
		var d = MatchResultCalculator.compute(draw, a, b, "A", "B", false, null, 11, pr);
		assertThat(d.outcome()).isEqualTo(Outcome.DRAW);
		assertThat(d.home().points()).isEqualTo(3);
		assertThat(d.away().points()).isEqualTo(1);

		List<Row> t = StandingsCalculator.compute(List.of(new TeamRef(a, "A", "A"), new TeamRef(b, "B", "A")),
				List.of(line(r.home()), line(r.away())), false);
		// A: runs 450 / 12 wkts lost = 37.5 ; against 300 / 20 wkts taken... wicketsTaken(A)=20 -> 15 ; 37.5/15 = 2.5
		assertThat(t.get(0).team()).isEqualTo("A");
		assertThat(t.get(0).quotient()).isEqualByComparingTo("2.5000");
		assertThat(t.get(0).points()).isEqualByComparingTo("6");
	}

	static Line line(MatchResultCalculator.TeamLine l) {
		return new Line(l.teamId(), l.result(), BigDecimal.valueOf(l.points()), l.runsFor(), l.ballsFaced(), l.runsAgainst(),
				l.ballsBowled(), l.wicketsLost(), l.wicketsTaken());
	}
}
