package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;

import com.inningshq.creaseos.scoring.BallEvent;
import com.inningshq.creaseos.scoring.BallEventType;
import com.inningshq.creaseos.scoring.ExtraType;
import com.inningshq.creaseos.scoring.Scorecard;
import com.inningshq.creaseos.scoring.ScorecardProjector;
import com.inningshq.creaseos.scoring.ScorecardProjector.Context;
import com.inningshq.creaseos.scoring.WicketType;
import com.inningshq.creaseos.tournament.MatchStatus;
import com.inningshq.creaseos.tournament.TournamentFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ScorecardProjectorTests {

	final UUID home = UUID.randomUUID();
	final UUID away = UUID.randomUUID();
	final UUID bat1 = UUID.randomUUID();
	final UUID bat2 = UUID.randomUUID();
	final UUID bowl = UUID.randomUUID();
	final UUID bowl2 = UUID.randomUUID();
	final List<BallEvent> log = new ArrayList<>();

	Context ctx(TournamentFormat f, Integer overs) {
		return new Context(UUID.randomUUID(), MatchStatus.SCHEDULED, f, overs, 11, 4,
				Map.of(home, "Home", away, "Away"), Map.of(bat1, "Bat One", bat2, "Bat Two", bowl, "Bowler", bowl2, "Bowler Two"));
	}

	BallEvent ev(int innings, UUID batting, UUID striker, UUID nonStriker, UUID bowler, int bat, ExtraType x, int extra) {
		BallEvent e = new BallEvent();
		e.setClientEventUuid(UUID.randomUUID());
		e.setSeqNo(log.size() + 1);
		e.setInningsNo((short) innings);
		e.setBattingTeamId(batting);
		e.setStrikerId(striker);
		e.setNonStrikerId(nonStriker);
		e.setBowlerId(bowler);
		e.setRunsOffBat((short) bat);
		e.setExtraType(x);
		e.setExtraRuns((short) extra);
		e.setRecordedAtClient(Instant.now());
		log.add(e);
		return e;
	}

	BallEvent control(BallEventType type, int innings, UUID target) {
		BallEvent e = new BallEvent();
		e.setClientEventUuid(UUID.randomUUID());
		e.setSeqNo(log.size() + 1);
		e.setEventType(type);
		e.setInningsNo((short) innings);
		e.setTargetEventUuid(target);
		e.setRecordedAtClient(Instant.now());
		log.add(e);
		return e;
	}

	@Test
	void runsExtrasAndOversAreCountedPerCricketRules() {
		ev(1, home, bat1, bat2, bowl, 4, null, 0);
		ev(1, home, bat1, bat2, bowl, 0, ExtraType.WIDE, 1);
		ev(1, home, bat1, bat2, bowl, 2, ExtraType.NO_BALL, 1);
		ev(1, home, bat1, bat2, bowl, 0, ExtraType.LEG_BYE, 2);
		ev(1, home, bat1, bat2, bowl, 6, null, 0);

		Scorecard c = ScorecardProjector.project(ctx(TournamentFormat.T20, 20), log);
		Scorecard.Innings i = c.innings().get(0);
		assertThat(i.runs()).isEqualTo(4 + 1 + 3 + 2 + 6);
		assertThat(i.legalBalls()).isEqualTo(3);
		assertThat(i.overs()).isEqualTo("0.3");
		assertThat(i.extras().total()).isEqualTo(1 + 1 + 2);
		Scorecard.Batter b1 = i.batting().stream().filter(b -> b.playerId().equals(bat1)).findFirst().orElseThrow();
		assertThat(b1.runs()).isEqualTo(4 + 2 + 6);
		assertThat(b1.balls()).isEqualTo(4); // wide is not faced
		assertThat(b1.fours()).isEqualTo(1);
		assertThat(b1.sixes()).isEqualTo(1);
		Scorecard.Bowler bw = i.bowling().get(0);
		assertThat(bw.runs()).isEqualTo(4 + 1 + 3 + 6); // leg byes are not charged to the bowler
		assertThat(c.status()).isEqualTo(MatchStatus.LIVE);
	}

	@Test
	void wicketsCreditTheBowlerOnlyForBowlerDismissals() {
		BallEvent w = ev(1, home, bat1, bat2, bowl, 0, null, 0);
		w.setWicket(true);
		w.setWicketType(WicketType.BOWLED);
		w.setDismissedPlayerId(bat1);
		BallEvent ro = ev(1, home, bat2, bat1, bowl, 1, null, 0);
		ro.setWicket(true);
		ro.setWicketType(WicketType.RUN_OUT);
		ro.setDismissedPlayerId(bat2);

		Scorecard.Innings i = ScorecardProjector.project(ctx(TournamentFormat.T20, 20), log).innings().get(0);
		assertThat(i.wickets()).isEqualTo(2);
		assertThat(i.bowling().get(0).wickets()).isEqualTo(1);
		assertThat(i.fallOfWickets()).extracting(Scorecard.FallOfWicket::runs).containsExactly(0, 1);
		assertThat(i.batting()).allMatch(Scorecard.Batter::out);
	}

	@Test
	void undoRemovesTheTargetAndReplayIsDeterministic() {
		BallEvent six = ev(1, home, bat1, bat2, bowl, 6, null, 0);
		ev(1, home, bat1, bat2, bowl, 1, null, 0);
		control(BallEventType.UNDO, 1, six.getClientEventUuid());

		Context ctx = ctx(TournamentFormat.T20, 20);
		Scorecard a = ScorecardProjector.project(ctx, log);
		Scorecard b = ScorecardProjector.project(ctx, log);
		assertThat(a.innings().get(0).runs()).isEqualTo(1);
		assertThat(a.innings().get(0).legalBalls()).isEqualTo(1);
		assertThat(a).isEqualTo(b);
		assertThat(a.lastSeqNo()).isEqualTo(3);
	}

	@Test
	void chaseTargetAndInningsBreakAndMatchEnd() {
		ev(1, home, bat1, bat2, bowl, 6, null, 0);
		control(BallEventType.INNINGS_END, 1, null);
		Scorecard mid = ScorecardProjector.project(ctx(TournamentFormat.T20, 20), log);
		assertThat(mid.status()).isEqualTo(MatchStatus.INNINGS_BREAK);

		ev(2, away, bat1, bat2, bowl2, 2, null, 0);
		Scorecard chase = ScorecardProjector.project(ctx(TournamentFormat.T20, 20), log);
		Scorecard.Chase c = chase.innings().get(1).chase();
		assertThat(c.target()).isEqualTo(7);
		assertThat(c.runsNeeded()).isEqualTo(5);
		assertThat(c.ballsRemaining()).isEqualTo(119);
		assertThat(chase.status()).isEqualTo(MatchStatus.LIVE);

		control(BallEventType.MATCH_END, 2, null);
		assertThat(ScorecardProjector.project(ctx(TournamentFormat.T20, 20), log).status()).isEqualTo(MatchStatus.COMPLETED);
	}

	@Test
	void ruleBreaksBecomeWarningsNotRejections() {
		for (int i = 0; i < 25; i++) {
			ev(1, home, bat1, bat2, bowl, 0, null, 0);
		}
		Scorecard c = ScorecardProjector.project(ctx(TournamentFormat.CUSTOM_OVERS, 4), log);
		assertThat(c.warnings()).anyMatch(w -> w.contains("more than 4 overs"));
		assertThat(c.warnings()).anyMatch(w -> w.contains("Bowler bowled more than 4 overs"));
	}

	@Test
	void multiDayCardsShowLeadInsteadOfChase() {
		ev(1, home, bat1, bat2, bowl, 6, null, 0);
		ev(2, away, bat1, bat2, bowl2, 2, null, 0);
		Scorecard c = ScorecardProjector.project(ctx(TournamentFormat.MULTI_DAY_2, null), log);
		assertThat(c.innings().get(1).chase()).isNull();
		assertThat(c.leadByTeam().get(home)).isEqualTo(4);
		assertThat(c.leadByTeam().get(away)).isEqualTo(-4);
	}
}
