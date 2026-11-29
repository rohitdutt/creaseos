package com.inningshq.creaseos.scoring;

import com.inningshq.creaseos.tournament.MatchStatus;
import com.inningshq.creaseos.tournament.TournamentFormat;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Pure function from the event stream to a {@link Scorecard}. Undone events are skipped, so replaying the same
 * events always gives the same card. Rule problems (too many overs, too many wickets, a bowler over quota) are
 * reported as warnings, never rejected: the event store records what the umpires ruled.
 */
public final class ScorecardProjector {

	public record Context(UUID matchId, MatchStatus status, TournamentFormat format, Integer oversPerInnings,
			int playersPerSide, int maxOversPerBowler, Map<UUID, String> teamNames, Map<UUID, String> playerNames) {
	}

	private static final Set<WicketType> BOWLER_CREDIT = EnumSet.of(WicketType.BOWLED, WicketType.CAUGHT,
			WicketType.LBW, WicketType.STUMPED, WicketType.HIT_WICKET, WicketType.HIT_BALL_TWICE);

	private ScorecardProjector() {
	}

	public static Scorecard project(Context ctx, List<BallEvent> events) {
		Set<UUID> undone = new HashSet<>();
		Map<UUID, BallEvent> byClientId = new HashMap<>();
		for (BallEvent e : events) {
			byClientId.put(e.getClientEventUuid(), e);
		}
		for (BallEvent e : events) {
			if (e.getEventType() == BallEventType.UNDO) {
				undone.add(e.getTargetEventUuid());
			}
		}
		boolean limited = isLimitedOvers(ctx.format());
		Map<Integer, InningsAcc> byInnings = new TreeMap<>();
		boolean matchEnded = false;
		List<String> warnings = new ArrayList<>();
		BallEvent lastDelivery = null;
		int lastSeq = 0;
		for (BallEvent e : events) {
			lastSeq = Math.max(lastSeq, e.getSeqNo());
			if (e.getEventType() == BallEventType.UNDO || undone.contains(e.getClientEventUuid())) {
				continue;
			}
			InningsAcc acc = byInnings.computeIfAbsent((int) e.getInningsNo(), InningsAcc::new);
			switch (e.getEventType()) {
				case DELIVERY -> {
					acc.deliver(e, ctx);
					lastDelivery = e;
				}
				case PENALTY -> acc.penalty(e);
				case INNINGS_END -> acc.closed = true;
				case MATCH_END -> matchEnded = true;
				default -> {
				}
			}
		}

		Map<UUID, Integer> totals = new LinkedHashMap<>();
		List<Scorecard.Innings> cards = new ArrayList<>();
		for (InningsAcc a : byInnings.values()) {
			if (a.battingTeamId != null) {
				totals.merge(a.battingTeamId, a.runs, Integer::sum);
			}
		}
		for (InningsAcc a : byInnings.values()) {
			Scorecard.Chase chase = null;
			if (limited && a.no == 2 && byInnings.containsKey(1) && ctx.oversPerInnings() != null) {
				int target = byInnings.get(1).runs + 1;
				int needed = Math.max(0, target - a.runs);
				int left = Math.max(0, ctx.oversPerInnings() * 6 - a.legalBalls);
				chase = new Scorecard.Chase(target, needed, left, left == 0 ? null : round2(needed * 6.0 / left));
			}
			cards.add(a.toCard(ctx, chase));
			a.warn(ctx, limited, warnings);
		}
		Map<UUID, Integer> lead = new LinkedHashMap<>();
		if (!limited && totals.size() == 2) {
			List<UUID> teams = new ArrayList<>(totals.keySet());
			lead.put(teams.get(0), totals.get(teams.get(0)) - totals.get(teams.get(1)));
			lead.put(teams.get(1), totals.get(teams.get(1)) - totals.get(teams.get(0)));
		}
		Scorecard.Live live = null;
		if (lastDelivery != null) {
			InningsAcc cur = byInnings.get((int) lastDelivery.getInningsNo());
			live = new Scorecard.Live(lastDelivery.getInningsNo(), lastDelivery.getStrikerId(),
					lastDelivery.getNonStrikerId(), lastDelivery.getBowlerId(), cur.recent());
		}
		MatchStatus status = ctx.status();
		if (status != MatchStatus.ABANDONED && status != MatchStatus.LOCKED && !byInnings.isEmpty()) {
			if (matchEnded) {
				status = MatchStatus.COMPLETED;
			} else {
				InningsAcc last = byInnings.values().stream().reduce((a, b) -> b).orElseThrow();
				status = last.closed ? MatchStatus.INNINGS_BREAK : MatchStatus.LIVE;
			}
		}
		return new Scorecard(ctx.matchId(), status, ctx.format().name(), ctx.oversPerInnings(), lastSeq,
				matchEnded, cards, totals, lead, live, warnings);
	}

	public static boolean isLimitedOvers(TournamentFormat f) {
		return f != TournamentFormat.MULTI_DAY_2 && f != TournamentFormat.MULTI_DAY_3 && f != TournamentFormat.MULTI_DAY_4;
	}

	static double round2(double v) {
		return Math.round(v * 100.0) / 100.0;
	}

	static String overs(int legalBalls) {
		return (legalBalls / 6) + "." + (legalBalls % 6);
	}

	/** Mutable accumulator for one innings. */
	private static final class InningsAcc {
		final int no;
		UUID battingTeamId;
		int runs;
		int wickets;
		int legalBalls;
		boolean closed;
		int wides, noBalls, byes, legByes, penalty;
		int partnershipRuns, partnershipBalls;
		final Map<UUID, BatAcc> batters = new LinkedHashMap<>();
		final Map<UUID, BowlAcc> bowlers = new LinkedHashMap<>();
		final List<Scorecard.FallOfWicket> fow = new ArrayList<>();
		final List<String> recent = new ArrayList<>();
		Map<UUID, String> names = Map.of();

		InningsAcc(int no) {
			this.no = no;
		}

		void deliver(BallEvent e, Context ctx) {
			names = ctx.playerNames();
			battingTeamId = e.getBattingTeamId();
			BatAcc striker = batters.computeIfAbsent(e.getStrikerId(), k -> new BatAcc());
			batters.computeIfAbsent(e.getNonStrikerId(), k -> new BatAcc());
			BowlAcc bowler = bowlers.computeIfAbsent(e.getBowlerId(), k -> new BowlAcc());
			ExtraType x = e.getExtraType();
			boolean wide = x == ExtraType.WIDE;
			boolean noBall = x == ExtraType.NO_BALL;
			boolean legal = !wide && !noBall;
			int bat = e.getRunsOffBat();
			int extra = e.getExtraRuns();
			runs += bat + extra;
			partnershipRuns += bat + extra;
			if (legal) {
				legalBalls++;
				bowler.legalBalls++;
			}
			if (!wide) {
				striker.balls++;
				partnershipBalls++;
			}
			striker.runs += bat;
			if (bat == 4) {
				striker.fours++;
			} else if (bat == 6) {
				striker.sixes++;
			}
			bowler.runs += bat;
			if (wide) {
				wides += extra;
				bowler.wides += extra;
				bowler.runs += extra;
			} else if (noBall) {
				noBalls += extra;
				bowler.noBalls += extra;
				bowler.runs += extra;
			} else if (x == ExtraType.BYE) {
				byes += extra;
			} else if (x == ExtraType.LEG_BYE) {
				legByes += extra;
			} else if (x == ExtraType.PENALTY) {
				penalty += extra;
			}
			if (e.isWicket()) {
				UUID out = e.getDismissedPlayerId() != null ? e.getDismissedPlayerId() : e.getStrikerId();
				BatAcc b = batters.computeIfAbsent(out, k -> new BatAcc());
				b.out = true;
				b.howOut = e.getWicketType() == null ? null : e.getWicketType().name();
				b.fielderId = e.getFielderId();
				boolean credit = e.getWicketType() != null && BOWLER_CREDIT.contains(e.getWicketType());
				if (credit) {
					b.bowlerId = e.getBowlerId();
					bowler.wickets++;
				}
				wickets++;
				fow.add(new Scorecard.FallOfWicket(wickets, runs, out, ctx.playerNames().get(out), overs(legalBalls)));
				partnershipRuns = 0;
				partnershipBalls = 0;
			}
			recent.add(label(e));
			if (recent.size() > 12) {
				recent.remove(0);
			}
		}

		void penalty(BallEvent e) {
			battingTeamId = e.getBattingTeamId() != null ? e.getBattingTeamId() : battingTeamId;
			runs += e.getExtraRuns();
			penalty += e.getExtraRuns();
		}

		List<String> recent() {
			return List.copyOf(recent);
		}

		static String label(BallEvent e) {
			String base;
			ExtraType x = e.getExtraType();
			if (x == ExtraType.WIDE) {
				base = "Wd" + (e.getExtraRuns() > 1 ? "+" + (e.getExtraRuns() - 1) : "");
			} else if (x == ExtraType.NO_BALL) {
				base = "Nb" + (e.getRunsOffBat() > 0 ? "+" + e.getRunsOffBat() : "");
			} else if (x == ExtraType.BYE) {
				base = "B" + e.getExtraRuns();
			} else if (x == ExtraType.LEG_BYE) {
				base = "Lb" + e.getExtraRuns();
			} else {
				base = String.valueOf(e.getRunsOffBat());
			}
			return e.isWicket() ? (base.equals("0") ? "W" : base + "W") : base;
		}

		void warn(Context ctx, boolean limited, List<String> warnings) {
			if (limited && ctx.oversPerInnings() != null && legalBalls > ctx.oversPerInnings() * 6) {
				warnings.add("Innings " + no + " has more than " + ctx.oversPerInnings() + " overs");
			}
			if (wickets > ctx.playersPerSide() - 1) {
				warnings.add("Innings " + no + " has " + wickets + " wickets, more than a side can lose");
			}
			if (limited && ctx.maxOversPerBowler() > 0) {
				bowlers.forEach((id, b) -> {
					if (b.legalBalls > ctx.maxOversPerBowler() * 6) {
						warnings.add("Innings " + no + ": " + ctx.playerNames().getOrDefault(id, id.toString())
								+ " bowled more than " + ctx.maxOversPerBowler() + " overs");
					}
				});
			}
		}

		Scorecard.Innings toCard(Context ctx, Scorecard.Chase chase) {
			List<Scorecard.Batter> bat = new ArrayList<>();
			batters.forEach((id, b) -> bat.add(new Scorecard.Batter(id, ctx.playerNames().get(id), b.runs, b.balls,
					b.fours, b.sixes, b.out, b.howOut, b.bowlerId, b.fielderId)));
			List<Scorecard.Bowler> bowl = new ArrayList<>();
			bowlers.forEach((id, b) -> bowl.add(new Scorecard.Bowler(id, ctx.playerNames().get(id), b.legalBalls,
					overs(b.legalBalls), b.runs, b.wickets, b.wides, b.noBalls,
					b.legalBalls == 0 ? 0.0 : round2(b.runs * 6.0 / b.legalBalls))));
			int extrasTotal = wides + noBalls + byes + legByes + penalty;
			return new Scorecard.Innings(no, battingTeamId, ctx.teamNames().get(battingTeamId), runs, wickets,
					legalBalls, overs(legalBalls), legalBalls == 0 ? 0.0 : round2(runs * 6.0 / legalBalls),
					new Scorecard.Extras(wides, noBalls, byes, legByes, penalty, extrasTotal), bat, bowl,
					List.copyOf(fow), new Scorecard.Partnership(partnershipRuns, partnershipBalls), closed,
					wickets >= ctx.playersPerSide() - 1, chase);
		}
	}

	private static final class BatAcc {
		int runs, balls, fours, sixes;
		boolean out;
		String howOut;
		UUID bowlerId, fielderId;
	}

	private static final class BowlAcc {
		int legalBalls, runs, wickets, wides, noBalls;
	}
}
