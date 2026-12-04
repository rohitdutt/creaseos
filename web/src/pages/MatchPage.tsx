import { useEffect, useState } from "react";
import { useParams, useSearchParams } from "react-router-dom";
import { publicGet } from "../api";
import { AdminLink, Badge, Ball } from "../components";
import { label } from "../format";
import type { Innings, Scorecard } from "../types";

/** Live scorecard: first card over plain HTTP, then server-sent events; falls back to polling if the stream drops. */
export default function MatchPage() {
  const { id = "" } = useParams();
  const tournamentId = useSearchParams()[0].get("t");
  const [card, setCard] = useState<Scorecard | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [mode, setMode] = useState<"live" | "polling">("live");

  useEffect(() => {
    let closed = false;
    let source: EventSource | null = null;
    let timer: number | undefined;

    const poll = () => {
      publicGet<Scorecard>(`/public/matches/${id}/scorecard`).then(
        (c) => { if (!closed) { setCard(c); setError(null); } },
        (e: unknown) => { if (!closed) setError(e instanceof Error ? e.message : String(e)); },
      );
    };

    poll();
    source = new EventSource(`/api/v1/public/matches/${id}/stream`);
    source.addEventListener("scorecard", (ev) => {
      try {
        const body = JSON.parse((ev as MessageEvent<string>).data) as Scorecard;
        if (!closed) { setCard(body); setError(null); setMode("live"); }
      } catch {
        /* ignore a malformed frame, the next one replaces it */
      }
    });
    source.onerror = () => {
      // EventSource retries by itself; meanwhile poll so the page stays fresh.
      if (!closed) setMode("polling");
      if (timer === undefined) timer = window.setInterval(poll, 5000);
    };
    source.onopen = () => {
      if (timer !== undefined) { window.clearInterval(timer); timer = undefined; }
      if (!closed) setMode("live");
    };
    return () => {
      closed = true;
      source?.close();
      if (timer !== undefined) window.clearInterval(timer);
    };
  }, [id]);

  if (error && !card) return <p className="error" role="alert">{error}</p>;
  if (!card) return <p className="muted">Loading…</p>;

  return (
    <section>
      <h1>Scorecard</h1>
      <p>
        <Badge text={label(card.status)} tone={card.status === "LIVE" ? "live" : "done"} />{" "}
        <span className="muted">{mode === "live" ? "updating live" : "reconnecting, refreshing every 5 s"}</span>
      </p>
      {card.innings.length === 0 && <p className="muted">The match has not started.</p>}
      {tournamentId && !card.matchEnded && (
        <AdminLink to={`/admin/tournaments/${encodeURIComponent(tournamentId)}/matches/${encodeURIComponent(id)}/score`} text="Score this match" />
      )}
      {card.innings.map((i) => <InningsView key={i.inningsNo} i={i} live={card.live?.inningsNo === i.inningsNo ? card.live : null} />)}
      {card.warnings.length > 0 && <ul className="warn">{card.warnings.map((w) => <li key={w}>{w}</li>)}</ul>}
    </section>
  );
}

function InningsView({ i, live }: { i: Innings; live: Scorecard["live"] }) {
  return (
    <article className="innings">
      <div className="scoreboard">
        <div className="scoreboard-top"><h2>{i.battingTeam}</h2><span>Innings {i.inningsNo}</span></div>
        <div className="score">
          <strong>{i.runs}<span>/{i.wickets}</span></strong>
          <dl><div><dt>Overs</dt><dd>{i.overs}</dd></div><div><dt>Run rate</dt><dd>{i.runRate.toFixed(2)}</dd></div></dl>
        </div>
        {live && live.recentBalls.length > 0 && (
          <div className="over-strip"><span>Recent</span><ol className="balls" aria-label="Recent balls">{live.recentBalls.map((b, k) => <Ball key={k} text={b} />)}</ol></div>
        )}
      </div>
      {i.chase && (
        <p className="banner">Needs {i.chase.runsNeeded} from {i.chase.ballsRemaining} balls (target {i.chase.target}
          {i.chase.requiredRate !== null ? `, RRR ${i.chase.requiredRate.toFixed(2)}` : ""})</p>
      )}
      <div className="table-wrap">
        <table>
          <thead><tr><th>Batter</th><th></th><th>R</th><th>B</th><th>4s</th><th>6s</th></tr></thead>
          <tbody>
            {i.batting.map((b) => (
              <tr key={b.playerId}>
                <td>{b.name}</td><td className="muted">{b.out ? b.howOut ?? "out" : "not out"}</td>
                <td><strong>{b.runs}</strong></td><td>{b.balls}</td><td>{b.fours}</td><td>{b.sixes}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="muted">Extras {i.extras.total} (w {i.extras.wides}, nb {i.extras.noBalls}, b {i.extras.byes}, lb {i.extras.legByes})</p>
      <div className="table-wrap">
        <table>
          <thead><tr><th>Bowler</th><th>O</th><th>R</th><th>W</th><th>Econ</th></tr></thead>
          <tbody>
            {i.bowling.map((b) => (
              <tr key={b.playerId}><td>{b.name}</td><td>{b.overs}</td><td>{b.runs}</td><td><strong>{b.wickets}</strong></td><td>{b.economy.toFixed(2)}</td></tr>
            ))}
          </tbody>
        </table>
      </div>
      {i.fallOfWickets.length > 0 && (
        <p className="muted">Fall of wickets: {i.fallOfWickets.map((f) => `${f.runs}-${f.wicketNo} (${f.name}, ${f.overs})`).join(", ")}</p>
      )}
    </article>
  );
}
