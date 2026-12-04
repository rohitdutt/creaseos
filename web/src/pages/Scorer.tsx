import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useParams } from "react-router-dom";
import { authGet, authSend, publicGet } from "../api";
import { Ball } from "../components";
import { label } from "../format";
import { useLoad } from "../hooks";
import {
  flush, loadState, newId, saveState,
  type BallPayload, type ExtraType, type LogEntry, type ScorerState,
} from "../scorer/queue";
import type { Fixture, PlayerSummary, Scorecard, SquadPlayer } from "../types";
import { ErrorText, Icon, PageHeader } from "../ui";

const EXTRAS = [["WIDE", "Wide"], ["NO_BALL", "No ball"], ["BYE", "Bye"], ["LEG_BYE", "Leg bye"]] as const;

const WICKETS = ["BOWLED", "CAUGHT", "LBW", "RUN_OUT", "STUMPED", "HIT_WICKET", "RETIRED_OUT", "OBSTRUCTING_FIELD", "HIT_BALL_TWICE", "TIMED_OUT"];

function useTeamPlayers(tournamentId: string, teamId: string | undefined) {
  return useLoad(async () => {
    if (!teamId) return [] as PlayerSummary[];
    const squad = await authGet<SquadPlayer[]>(`/tournaments/${tournamentId}/teams/${teamId}/squad`);
    return Promise.all(
      squad.map((s) =>
        authGet<PlayerSummary>(`/players/${s.playerId}`).catch(
          () => ({ id: s.playerId, fullName: s.playerId.slice(0, 8), playerCode: "" }) as PlayerSummary),
      ),
    );
  }, [tournamentId, teamId]);
}

export default function Scorer() {
  const { tournamentId = "", matchId = "" } = useParams();
  const fixtures = useLoad(() => publicGet<Fixture[]>(`/public/tournaments/${tournamentId}/fixtures`), [tournamentId]);
  const fixture = fixtures.data?.find((f) => f.id === matchId);
  if (fixtures.loading) return <p className="muted">Loading…</p>;
  if (!fixture) return <p className="error">Match not found.</p>;
  return <ScorerInner tournamentId={tournamentId} matchId={matchId} fixture={fixture} />;
}

function ScorerInner({ tournamentId, matchId, fixture }: { tournamentId: string; matchId: string; fixture: Fixture }) {
  const [state, setState] = useState<ScorerState>(() => loadState(matchId));
  const [online, setOnline] = useState(true);
  const [syncError, setSyncError] = useState<{ message: string; index: number | null } | null>(null);
  const [innings, setInnings] = useState(() => Math.max(1, ...loadState(matchId).log.map((l) => l.inningsNo)));
  const [battingHome, setBattingHome] = useState(true);
  const [striker, setStriker] = useState("");
  const [nonStriker, setNonStriker] = useState("");
  const [bowler, setBowler] = useState("");
  const [wicketOn, setWicketOn] = useState(false);
  const [wicketType, setWicketType] = useState("CAUGHT");
  const [dismissed, setDismissed] = useState<"striker" | "nonStriker">("striker");
  const [pendingExtra, setPendingExtra] = useState<ExtraType | null>(null);
  const [tossMsg, setTossMsg] = useState<string | null>(null);
  const [card, setCard] = useState<Scorecard | null>(null);
  const busy = useRef(false);

  const battingTeamId = battingHome ? fixture.homeTeamId : fixture.awayTeamId;
  const fieldingTeamId = battingHome ? fixture.awayTeamId : fixture.homeTeamId;
  const batters = useTeamPlayers(tournamentId, battingTeamId);
  const bowlers = useTeamPlayers(tournamentId, fieldingTeamId);
  const nameOf = useMemo(() => {
    const m = new Map<string, string>();
    [...(batters.data ?? []), ...(bowlers.data ?? [])].forEach((p) => m.set(p.id, p.fullName));
    return (id: string) => m.get(id) ?? id.slice(0, 8);
  }, [batters.data, bowlers.data]);

  const persist = useCallback((next: ScorerState) => {
    saveState(matchId, next);
    setState(next);
  }, [matchId]);

  const sync = useCallback(async () => {
    if (busy.current) return;
    busy.current = true;
    try {
      let cur = loadState(matchId);
      while (cur.pending.length > 0) {
        const r = await flush(matchId, cur.pending);
        if (r.kind === "offline") { setOnline(false); return; }
        setOnline(true);
        if (r.kind === "rejected") { setSyncError({ message: r.message, index: r.index }); return; }
        setSyncError(null);
        cur = { ...cur, pending: cur.pending.slice(r.sent) };
        saveState(matchId, cur);
        setState(cur);
      }
      publicGet<Scorecard>(`/public/matches/${matchId}/scorecard`).then(setCard, () => undefined);
    } finally {
      busy.current = false;
    }
  }, [matchId]);

  useEffect(() => {
    void sync();
    const t = window.setInterval(() => void sync(), 8000);
    const on = () => void sync();
    window.addEventListener("online", on);
    return () => { window.clearInterval(t); window.removeEventListener("online", on); };
  }, [sync]);

  const live = state.log.filter((l) => l.inningsNo === innings && !l.undone && l.kind === "DELIVERY");
  const legalBalls = live.filter((l) => l.legal).length;
  const runs = live.reduce((a, l) => a + l.runs, 0);
  const wkts = live.filter((l) => l.wicket).length;
  const over = Math.floor(legalBalls / 6);
  const ballInOver = (legalBalls % 6) + 1;
  // Deliveries of the over in progress; just after an over ends, that completed over stays visible.
  let seen = 0;
  const overs: LogEntry[][] = [];
  for (const l of live) {
    const n = Math.floor(seen / 6);
    (overs[n] ??= []).push(l);
    if (l.legal) seen++;
  }
  const shownOver = overs[overs.length - 1] ?? [];
  const overDone = shownOver.filter((l) => l.legal).length === 6;
  const ready = striker && nonStriker && bowler && striker !== nonStriker;

  function enqueue(payload: BallPayload, entry: LogEntry) {
    persist({ pending: [...state.pending, payload], log: [...state.log, entry] });
    setTimeout(() => void sync(), 0);
  }

  function score(bat: number) {
    if (!ready) return;
    const extra = pendingExtra;
    if ((extra === "BYE" || extra === "LEG_BYE") && bat === 0) return; // a bye needs at least one run
    const uuid = newId();
    const wideOrNb = extra === "WIDE" || extra === "NO_BALL";
    const extraRuns = extra === null ? 0 : wideOrNb ? 1 + (extra === "WIDE" ? bat : 0) : bat;
    const runsOffBat = extra === "WIDE" || extra === "BYE" || extra === "LEG_BYE" ? 0 : bat;
    const dismissedId = wicketOn ? (dismissed === "striker" ? striker : nonStriker) : undefined;
    const payload: BallPayload = {
      clientEventUuid: uuid, eventType: "DELIVERY", inningsNo: innings, overNo: over, ballNo: ballInOver,
      battingTeamId, strikerId: striker, nonStrikerId: nonStriker, bowlerId: bowler,
      runsOffBat: runsOffBat || undefined, extraType: extra ?? undefined, extraRuns: extraRuns || undefined,
      wicket: wicketOn || undefined, wicketType: wicketOn ? wicketType : undefined,
      dismissedPlayerId: dismissedId, recordedAtClient: new Date().toISOString(),
    };
    const total = runsOffBat + extraRuns;
    const legal = !wideOrNb;
    const text = `${extra ? { WIDE: "Wd", NO_BALL: "Nb", BYE: "B", LEG_BYE: "Lb" }[extra] : ""}${total === 0 && !extra ? "•" : total}${wicketOn ? " W" : ""}`;
    enqueue(payload, { uuid, inningsNo: innings, kind: "DELIVERY", text, legal, runs: total, wicket: wicketOn, undone: false });

    // Strike changes on an odd number of completed runs and at the end of an over; the scorer can still swap by hand.
    const completed = extra === "WIDE" ? bat : extra === "NO_BALL" ? runsOffBat : extra ? extraRuns : runsOffBat;
    let s = striker, n = nonStriker;
    if (completed % 2 === 1) [s, n] = [n, s];
    if (legal && (legalBalls + 1) % 6 === 0) { [s, n] = [n, s]; setBowler(""); }
    if (wicketOn) { if (dismissed === "striker") s = ""; else n = ""; }
    setStriker(s);
    setNonStriker(n);
    setWicketOn(false);
    setPendingExtra(null);
  }

  function undo() {
    const target = [...state.log].reverse().find((l) => !l.undone && l.kind === "DELIVERY" && l.inningsNo === innings);
    if (!target) return;
    const uuid = newId();
    const payload: BallPayload = {
      clientEventUuid: uuid, eventType: "UNDO", targetEventUuid: target.uuid, inningsNo: innings, overNo: over,
      ballNo: ballInOver, recordedAtClient: new Date().toISOString(),
    };
    persist({
      pending: [...state.pending, payload],
      log: state.log.map((l) => (l.uuid === target.uuid ? { ...l, undone: true } : l)),
    });
    setTimeout(() => void sync(), 0);
  }

  function endInnings() {
    if (!window.confirm("End this innings?")) return;
    enqueue({
      clientEventUuid: newId(), eventType: "INNINGS_END", inningsNo: innings, overNo: over, ballNo: ballInOver,
      battingTeamId, recordedAtClient: new Date().toISOString(),
    }, { uuid: newId(), inningsNo: innings, kind: "INNINGS_END", text: "Innings end", legal: false, runs: 0, wicket: false, undone: false });
    setInnings(innings + 1);
    setBattingHome(!battingHome);
    setStriker(""); setNonStriker(""); setBowler("");
  }

  function endMatch() {
    if (!window.confirm("End the match? Scoring stops after this.")) return;
    enqueue({
      clientEventUuid: newId(), eventType: "MATCH_END", inningsNo: innings, overNo: over, ballNo: ballInOver,
      battingTeamId, recordedAtClient: new Date().toISOString(),
    }, { uuid: newId(), inningsNo: innings, kind: "MATCH_END", text: "Match end", legal: false, runs: 0, wicket: false, undone: false });
  }

  async function toss(winner: string, decision: "BAT" | "BOWL") {
    setTossMsg(null);
    try {
      await authSend(`/matches/${matchId}/toss`, "POST", { winnerTeamId: winner, decision });
      setTossMsg("Toss recorded.");
      const batsFirst = decision === "BAT" ? winner : winner === fixture.homeTeamId ? fixture.awayTeamId : fixture.homeTeamId;
      setBattingHome(batsFirst === fixture.homeTeamId);
    } catch (e) {
      setTossMsg(e instanceof Error ? e.message : String(e));
    }
  }

  function discardRejected() {
    if (syncError?.index == null) return;
    const bad = state.pending[syncError.index];
    if (!bad) return;
    persist({ pending: state.pending.filter((p) => p !== bad), log: state.log.filter((l) => l.uuid !== bad.clientEventUuid) });
    setSyncError(null);
    void sync();
  }

  const rejectedEvent = syncError?.index != null ? state.pending[syncError.index] : undefined;
  const server = card?.innings.find((i) => i.inningsNo === innings);
  const battingName = battingHome ? fixture.homeTeam : fixture.awayTeam;
  const ended = card?.matchEnded || state.log.some((l) => l.kind === "MATCH_END");
  const runRate = legalBalls ? ((runs * 6) / legalBalls).toFixed(2) : "0.00";
  const missing = [!striker && "striker", !nonStriker && "non-striker", !bowler && "bowler"].filter(Boolean).join(", ");

  const batterStats = (id: string) => {
    const b = server?.batting.find((x) => x.playerId === id);
    return b ? `${b.runs} (${b.balls}) · ${b.fours}×4 · ${b.sixes}×6` : id ? "Yet to face" : "";
  };
  const bowlerStats = () => {
    const b = server?.bowling.find((x) => x.playerId === bowler);
    return b ? `${b.wickets}/${b.runs} in ${b.overs} ov · econ ${b.economy.toFixed(2)}` : bowler ? "First over" : "";
  };

  return (
    <section className="scorer">
      <PageHeader back={{ to: `/admin/tournaments/${tournamentId}`, label: "Tournament" }} title={`${fixture.homeTeam} v ${fixture.awayTeam}`} />

      <div className="scoreboard">
        <div className="scoreboard-top">
          <span>{battingName} · Innings {innings}</span>
          <span className={`sync ${!online ? "off" : state.pending.length ? "busy" : ""}`} role="status">
            {!online ? `Offline · ${state.pending.length} saved here` : state.pending.length ? `Sending ${state.pending.length}…` : "All balls saved"}
          </span>
        </div>
        <div className="score">
          <strong>{runs}<span>/{wkts}</span></strong>
          <dl>
            <div><dt>Overs</dt><dd>{over}.{legalBalls % 6}</dd></div>
            <div><dt>Run rate</dt><dd>{runRate}</dd></div>
            {server?.chase && <div><dt>Need</dt><dd>{server.chase.runsNeeded} off {server.chase.ballsRemaining}</dd></div>}
          </dl>
        </div>
        <div className="over-strip">
          <span>{overDone ? "Last over" : "This over"}</span>
          <ol className="balls" aria-label={overDone ? "Last over" : "This over"}>
            {shownOver.map((l) => <Ball key={l.uuid} text={l.text} />)}
            {!overDone && Array.from({ length: Math.max(0, 6 - shownOver.filter((l) => l.legal).length) }, (_, k) => <li key={`e${k}`} className="ball empty" aria-hidden="true" />)}
          </ol>
        </div>
      </div>

      {!online && <p className="banner" role="alert">You are offline. Keep scoring: balls are saved on this device and send when the connection returns.</p>}
      {syncError && (
        <div className="alert" role="alert">
          <p>The server rejected a ball: {syncError.message}</p>
          {rejectedEvent && <button className="secondary" onClick={discardRejected}>Discard the rejected ball</button>}
        </div>
      )}
      {ended && <p className="notice-good" role="status">This match has ended.</p>}

      {state.log.length === 0 && (
        <section className="panel" aria-labelledby="toss-h">
          <h2 id="toss-h">Toss</h2>
          <p className="muted">Record it once, before the first ball. Who won, and what did they choose?</p>
          <div className="grid2">
            {[fixture.homeTeamId, fixture.awayTeamId].map((id) => {
              const name = id === fixture.homeTeamId ? fixture.homeTeam : fixture.awayTeam;
              return (
                <div key={id} className="toss">
                  <strong>{name}</strong>
                  <div className="actions">
                    <button className="secondary" aria-label={`${name} won and chose to bat`} onClick={() => toss(id, "BAT")}>Chose to bat</button>
                    <button className="secondary" aria-label={`${name} won and chose to bowl`} onClick={() => toss(id, "BOWL")}>Chose to bowl</button>
                  </div>
                </div>
              );
            })}
          </div>
          {tossMsg && <p role="status">{tossMsg}</p>}
        </section>
      )}

      <div className="console">
        <section className="panel" aria-labelledby="crease-h">
          <div className="toolbar">
            <h2 id="crease-h">At the crease</h2>
            <button className="secondary" onClick={() => { setStriker(nonStriker); setNonStriker(striker); }}>Swap ends</button>
          </div>
          <PlayerSelect label="Striker" tag="On strike" note={batterStats(striker)} value={striker} onChange={setStriker} players={batters.data ?? []} exclude={[nonStriker]} />
          <PlayerSelect label="Non-striker" note={batterStats(nonStriker)} value={nonStriker} onChange={setNonStriker} players={batters.data ?? []} exclude={[striker]} />
          <PlayerSelect label="Bowler" note={bowlerStats()} value={bowler} onChange={setBowler} players={bowlers.data ?? []} exclude={[]} />
          <ErrorText message={batters.error ?? bowlers.error} />
        </section>

        <section className="panel pad" aria-labelledby="pad-h">
          <h2 id="pad-h">This ball</h2>
          <p className={ready ? "pad-hint" : "pad-hint need"} role="status">
            {ready ? "Tap the runs. Add an extra or a wicket first if there was one."
              : missing ? `Choose the ${missing} to start scoring.` : "Striker and non-striker must be different players."}
          </p>
          <div className="toggles" role="group" aria-label="Extra">
            {EXTRAS.map(([x, text]) => (
              <button key={x} className="toggle" aria-pressed={pendingExtra === x} onClick={() => setPendingExtra(pendingExtra === x ? null : x)}>{text}</button>
            ))}
            <button className="toggle out" aria-pressed={wicketOn} onClick={() => setWicketOn(!wicketOn)}>Wicket</button>
          </div>
          {wicketOn && (
            <div className="grid2 wicket-box">
              <label>How out
                <select value={wicketType} onChange={(e) => setWicketType(e.target.value)}>
                  {WICKETS.map((w) => <option key={w} value={w}>{label(w)}</option>)}
                </select>
              </label>
              <label>Who is out
                <select value={dismissed} onChange={(e) => setDismissed(e.target.value as "striker" | "nonStriker")}>
                  <option value="striker">{striker ? nameOf(striker) : "Striker"}</option>
                  <option value="nonStriker">{nonStriker ? nameOf(nonStriker) : "Non-striker"}</option>
                </select>
              </label>
            </div>
          )}
          <div className="keypad" role="group" aria-label="Runs">
            {[0, 1, 2, 3, 4, 5, 6].map((r) => {
              const bye = pendingExtra === "BYE" || pendingExtra === "LEG_BYE";
              return (
                <button key={r} className={`key ${r === 4 ? "four" : r === 6 ? "six" : ""}`} disabled={!ready || (bye && r === 0)} onClick={() => score(r)}>
                  <strong>{r}</strong>
                  <small>{pendingExtra ? { WIDE: "wide +", NO_BALL: "no ball", BYE: "byes", LEG_BYE: "leg byes" }[pendingExtra] : r === 0 ? "dot" : r === 4 ? "four" : r === 6 ? "six" : r === 1 ? "run" : "runs"}</small>
                </button>
              );
            })}
            <button className="key undo" onClick={undo} disabled={!live.length}><Icon name="back" /><small>Undo</small></button>
          </div>
        </section>
      </div>

      <div className="match-controls">
        {state.pending.length > 0 && <button className="secondary" onClick={() => void sync()}>Send now</button>}
        <span />
        <button className="secondary" onClick={endInnings}>End innings</button>
        <button className="outline-danger" onClick={endMatch}>End match</button>
      </div>
    </section>
  );
}

function PlayerSelect({ label: text, tag, note, value, onChange, players, exclude }: {
  label: string; tag?: string; note: string; value: string; onChange: (v: string) => void; players: PlayerSummary[]; exclude: string[];
}) {
  return (
    <div className={`crease ${tag ? "strike" : ""} ${value ? "" : "unset"}`}>
      <label>
        <span>{text}{tag && <em>{tag}</em>}</span>
        <select value={value} onChange={(e) => onChange(e.target.value)}>
          <option value="">Choose {text.toLowerCase()}</option>
          {players.filter((p) => !exclude.includes(p.id) || p.id === value).map((p) => <option key={p.id} value={p.id}>{p.fullName}</option>)}
        </select>
      </label>
      {note && <small>{note}</small>}
    </div>
  );
}
