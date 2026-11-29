import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { authGet, authSend, publicGet } from "../api";
import { label } from "../format";
import { useLoad } from "../hooks";
import {
  flush, loadState, newId, saveState,
  type BallPayload, type ExtraType, type LogEntry, type ScorerState,
} from "../scorer/queue";
import type { Fixture, PlayerSummary, Scorecard, SquadPlayer } from "../types";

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
  const recent = live.slice(-8);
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

  return (
    <section>
      <p><Link to={`/admin/tournaments/${tournamentId}`}>← Tournament</Link></p>
      <h1>{fixture.homeTeam} v {fixture.awayTeam}</h1>
      <p className={online ? "muted" : "error"} role="status">
        {online ? "Online" : "Offline: scoring is saved on this device and sends when the connection returns"} ·{" "}
        {state.pending.length} waiting to send{card ? ` · server status ${label(card.status)}` : ""}
      </p>
      {syncError && (
        <div className="error" role="alert">
          <p>The server rejected a batch: {syncError.message}</p>
          {rejectedEvent && <button className="secondary" onClick={discardRejected}>Discard the rejected ball ({rejectedEvent.eventType})</button>}
        </div>
      )}

      {state.log.length === 0 && (
        <fieldset>
          <legend>Toss (once, before the first ball)</legend>
          {[fixture.homeTeamId, fixture.awayTeamId].map((id) => (
            <p key={id}>
              {id === fixture.homeTeamId ? fixture.homeTeam : fixture.awayTeam} won and chose{" "}
              <button onClick={() => toss(id, "BAT")}>Bat</button>{" "}
              <button className="secondary" onClick={() => toss(id, "BOWL")}>Bowl</button>
            </p>
          ))}
          {tossMsg && <p role="status">{tossMsg}</p>}
        </fieldset>
      )}

      <h2>Innings {innings}: {runs}/{wkts} <small>({over}.{legalBalls % 6} ov)</small></h2>
      <p className="balls" aria-label="Recent balls">{recent.map((l) => <span key={l.uuid}>{l.text}</span>)}</p>

      <div className="grid3">
        <PlayerSelect label="Striker" value={striker} onChange={setStriker} players={batters.data ?? []} exclude={[nonStriker]} />
        <PlayerSelect label="Non-striker" value={nonStriker} onChange={setNonStriker} players={batters.data ?? []} exclude={[striker]} />
        <PlayerSelect label="Bowler" value={bowler} onChange={setBowler} players={bowlers.data ?? []} exclude={[]} />
      </div>
      <p><button className="secondary" onClick={() => { setStriker(nonStriker); setNonStriker(striker); }}>Swap ends</button></p>
      {!ready && <p className="muted">Pick a striker, non-striker and bowler to score.</p>}

      <div className="chips" role="group" aria-label="Extra">
        {(["WIDE", "NO_BALL", "BYE", "LEG_BYE"] as const).map((x) => (
          <button key={x} className={pendingExtra === x ? "" : "secondary"} onClick={() => setPendingExtra(pendingExtra === x ? null : x)}>
            {{ WIDE: "Wide", NO_BALL: "No ball", BYE: "Bye", LEG_BYE: "Leg bye" }[x]}
          </button>
        ))}
        <button className={wicketOn ? "danger" : "secondary"} onClick={() => setWicketOn(!wicketOn)}>Wicket</button>
      </div>
      {wicketOn && (
        <p>
          <select value={wicketType} onChange={(e) => setWicketType(e.target.value)} aria-label="How out">
            {WICKETS.map((w) => <option key={w} value={w}>{label(w)}</option>)}
          </select>{" "}
          <select value={dismissed} onChange={(e) => setDismissed(e.target.value as "striker" | "nonStriker")} aria-label="Who is out">
            <option value="striker">{striker ? nameOf(striker) : "Striker"} out</option>
            <option value="nonStriker">{nonStriker ? nameOf(nonStriker) : "Non-striker"} out</option>
          </select>
        </p>
      )}
      <div className="keypad">
        {[0, 1, 2, 3, 4, 5, 6].map((r) => (
          <button key={r} disabled={!ready} onClick={() => score(r)}>{pendingExtra === "WIDE" ? `Wd+${r}` : r}</button>
        ))}
      </div>
      <p>
        <button className="secondary" onClick={undo} disabled={!live.length}>Undo last ball</button>{" "}
        <button className="secondary" onClick={endInnings}>End innings</button>{" "}
        <button className="secondary" onClick={endMatch}>End match</button>{" "}
        <button className="secondary" onClick={() => void sync()}>Send now</button>
      </p>
    </section>
  );
}

function PlayerSelect({ label: text, value, onChange, players, exclude }: {
  label: string; value: string; onChange: (v: string) => void; players: PlayerSummary[]; exclude: string[];
}) {
  return (
    <label>{text}
      <select value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="">Choose…</option>
        {players.filter((p) => !exclude.includes(p.id) || p.id === value).map((p) => <option key={p.id} value={p.id}>{p.fullName}</option>)}
      </select>
    </label>
  );
}
