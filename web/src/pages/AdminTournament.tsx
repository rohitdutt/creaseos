import { useState, type FormEvent, type ReactNode } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { authGet, authSend, publicGet } from "../api";
import { useAuth } from "../auth";
import { State } from "../components";
import { dateTime, label } from "../format";
import { useLoad } from "../hooks";
import type { Fixture, OrgNode, PlayerListItem, Season, SquadPlayer, Team, Tournament } from "../types";

const LEVELS = ["SCHOOL", "INTER_SCHOOL", "CLUB", "INTER_CLUB", "DISTRICT", "DIVISIONAL", "INTER_DIVISIONAL", "STATE"];
export const AGES = ["U12", "U14", "U16", "U19", "U23", "SENIOR", "OPEN", "WOMEN_U19", "WOMEN_SENIOR"];
const FORMATS = ["T10", "T20", "CUSTOM_OVERS", "ONE_DAY", "MULTI_DAY_2", "MULTI_DAY_3", "MULTI_DAY_4"];
const BALLS = ["LEATHER", "TENNIS", "SOFT_BALL"];
const STATUSES = ["DRAFT", "REGISTRATION_OPEN", "ONGOING", "COMPLETED", "ARCHIVED"];

export function Select({ value, onChange, options, name }: { value: string; onChange: (v: string) => void; options: string[]; name: string }) {
  return (
    <label>{name}
      <select value={value} onChange={(e) => onChange(e.target.value)}>
        {options.map((o) => <option key={o} value={o}>{label(o)}</option>)}
      </select>
    </label>
  );
}

export function Form({ onSubmit, children, submit }: { onSubmit: () => Promise<void>; children: ReactNode; submit: string }) {
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  async function go(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await onSubmit();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setBusy(false);
    }
  }
  return (
    <form onSubmit={go}>
      {children}
      {error && <p className="error" role="alert">{error}</p>}
      <div><button disabled={busy}>{busy ? "Saving…" : submit}</button></div>
    </form>
  );
}

/** Used from the organisation page. */
export function TournamentsTab({ orgId }: { orgId: string }) {
  const nav = useNavigate();
  const list = useLoad(() => publicGet<Tournament[]>(`/public/tournaments?orgId=${orgId}`), [orgId]);
  const seasons = useLoad(() => authGet<Season[]>(`/orgs/${orgId}/seasons`), [orgId]);
  const [f, setF] = useState({ name: "", seasonId: "", level: "CLUB", age: "OPEN", format: "T20", ball: "LEATHER", overs: "", start: "", end: "" });
  const set = (k: keyof typeof f) => (v: string) => setF((p) => ({ ...p, [k]: v }));
  const seasonId = f.seasonId || seasons.data?.[0]?.id || "";

  async function create() {
    const t = await authSend<Tournament>("/tournaments", "POST", {
      hostOrgId: orgId, seasonId, name: f.name, competitionLevel: f.level, ageGroup: f.age, format: f.format, ballType: f.ball,
      oversPerInnings: f.overs ? Number(f.overs) : undefined, startDate: f.start || undefined, endDate: f.end || undefined,
    });
    setF((p) => ({ ...p, name: "" }));
    nav(`/admin/tournaments/${t.id}`, { state: { tournament: t } });
  }

  return (
    <>
      <State loading={list.loading} error={list.error}>
        <p className="muted">Only published tournaments are listed here. A new one is created as a draft and opens on its own page.</p>
        <ul>{list.data?.map((t) => <li key={t.id}><Link to={`/admin/tournaments/${t.id}`}>{t.name}</Link> <span className="muted">{label(t.status)}</span></li>)}</ul>
      </State>
      <h2>New tournament</h2>
      <Form onSubmit={create} submit="Create tournament">
        <label>Name<input value={f.name} onChange={(e) => set("name")(e.target.value)} required maxLength={200} /></label>
        <label>Season
          <select value={seasonId} onChange={(e) => set("seasonId")(e.target.value)} required>
            {seasons.data?.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
          </select>
        </label>
        <Select name="Level" value={f.level} onChange={set("level")} options={LEVELS} />
        <Select name="Age group" value={f.age} onChange={set("age")} options={AGES} />
        <Select name="Format" value={f.format} onChange={set("format")} options={FORMATS} />
        <Select name="Ball" value={f.ball} onChange={set("ball")} options={BALLS} />
        <label>Overs per innings (limited-overs formats; blank for the default)
          <input type="number" min={1} max={50} value={f.overs} onChange={(e) => set("overs")(e.target.value)} />
        </label>
        <label>Start date<input type="date" value={f.start} onChange={(e) => set("start")(e.target.value)} /></label>
        <label>End date<input type="date" value={f.end} onChange={(e) => set("end")(e.target.value)} /></label>
      </Form>
    </>
  );
}

export default function AdminTournament() {
  const { id = "" } = useParams();
  const { me } = useAuth();
  const fromCreate = (useLocation().state as { tournament?: Tournament } | null)?.tournament ?? null;
  const t = useLoad(
    () => publicGet<Tournament[]>("/public/tournaments").then((l) => l.find((x) => x.id === id) ?? fromCreate),
    [id]);
  // A draft has no public fixtures yet (the API answers 404), which is not an error for the admin.
  const fixtures = useLoad(() => publicGet<Fixture[]>(`/public/tournaments/${id}/fixtures`).catch(() => [] as Fixture[]), [id]);
  const orgs = useLoad(() => authGet<OrgNode[]>("/orgs/tree"), []);
  const [status, setStatus] = useState("");
  const [msg, setMsg] = useState<string | null>(null);

  // There is no endpoint that lists a tournament's teams, so they come from the fixtures plus the teams added from this browser.
  const storeKey = `creaseos.teams.${id}`;
  const [added, setAdded] = useState<Team[]>(() => {
    try { return JSON.parse(localStorage.getItem(storeKey) ?? "[]") as Team[]; } catch { return []; }
  });
  const remember = (x: Team) => setAdded((a) => {
    const next = [...a, x];
    try { localStorage.setItem(storeKey, JSON.stringify(next)); } catch { /* not persisted */ }
    return next;
  });
  const teams = new Map<string, string>();
  fixtures.data?.forEach((f) => { teams.set(f.homeTeamId, f.homeTeam); teams.set(f.awayTeamId, f.awayTeam); });
  const teamOrg = new Map<string, string>();
  added.forEach((x) => { teams.set(x.id, x.teamName); teamOrg.set(x.id, x.representingOrgId); });

  const flat: OrgNode[] = [];
  const walk = (n: OrgNode) => { flat.push(n); n.children.forEach(walk); };
  orgs.data?.forEach(walk);

  async function changeStatus() {
    setMsg(null);
    try {
      await authSend(`/tournaments/${id}/status`, "PATCH", { status });
      setMsg("Status updated.");
      t.reload();
    } catch (e) { setMsg(e instanceof Error ? e.message : String(e)); }
  }

  return (
    <>
      <p><Link to="/admin">← Organisations</Link></p>
      <State loading={t.loading} error={t.error}>
        {!t.data ? (
          <p className="muted">Tournament details are not available until it leaves draft.</p>
        ) : (
          <>
            <h1>{t.data.name}</h1>
            <p className="muted">{label(t.data.competitionLevel)} · {label(t.data.ageGroup)} · {label(t.data.format)} · {label(t.data.status)}</p>
            <p>
              <select value={status || t.data.status} onChange={(e) => setStatus(e.target.value)} aria-label="Status">
                {STATUSES.map((s) => <option key={s} value={s}>{label(s)}</option>)}
              </select>{" "}
              <button onClick={changeStatus}>Change status</button> {msg && <span role="status">{msg}</span>}
            </p>
          </>
        )}
      </State>

      <h2>Fixtures</h2>
      <State loading={fixtures.loading} error={fixtures.error}>
        <ul>
          {fixtures.data?.map((f) => (
            <li key={f.id}>
              {f.homeTeam} v {f.awayTeam} <span className="muted">{dateTime(f.scheduledStart)} · {label(f.status)}</span>{" "}
              <Link to={`/admin/tournaments/${id}/matches/${f.id}/score`}>Score</Link>
            </li>
          ))}
        </ul>
      </State>

      <h2>Add a team</h2>
      <AddTeam tournamentId={id} orgs={flat} onAdded={remember} />

      <h2>Squad</h2>
      <Squad tournamentId={id} teams={[...teams.entries()]} orgs={flat} teamOrg={teamOrg} />

      <h2>Add a match</h2>
      <AddMatch tournamentId={id} teams={[...teams.entries()]} myId={me?.user.id ?? ""} onAdded={fixtures.reload} />
    </>
  );
}

function AddTeam({ tournamentId, orgs, onAdded }: { tournamentId: string; orgs: OrgNode[]; onAdded: (t: Team) => void }) {
  const [org, setOrg] = useState("");
  const [name, setName] = useState("");
  const [group, setGroup] = useState("");
  return (
    <Form submit="Add team" onSubmit={async () => {
      const t = await authSend<Team>(`/tournaments/${tournamentId}/teams`, "POST", {
        representingOrgId: org || orgs[0]?.id, teamName: name, groupName: group || undefined });
      onAdded(t);
      setName("");
    }}>
      <label>Representing organisation
        <select value={org} onChange={(e) => setOrg(e.target.value)}>
          {orgs.map((o) => <option key={o.id} value={o.id}>{o.name}</option>)}
        </select>
      </label>
      <label>Team name<input value={name} onChange={(e) => setName(e.target.value)} required maxLength={150} /></label>
      <label>Group (optional)<input value={group} onChange={(e) => setGroup(e.target.value)} maxLength={32} /></label>
    </Form>
  );
}

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** A UUID goes to playerId; anything else is treated as the human-readable player code. */
function playerRef(input: string): { playerId: string } | { playerCode: string } {
  const v = input.trim();
  return UUID_RE.test(v) ? { playerId: v } : { playerCode: v };
}

function Squad({ tournamentId, teams, orgs, teamOrg }: {
  tournamentId: string; teams: [string, string][]; orgs: OrgNode[]; teamOrg: Map<string, string>;
}) {
  const [team, setTeam] = useState("");
  const teamId = team || teams[0]?.[0] || "";
  // Players are picked from the organisation the team represents (default: the one chosen when the team was added here).
  const [pickOrg, setPickOrg] = useState("");
  const orgId = pickOrg || teamOrg.get(teamId) || orgs[0]?.id || "";
  const pool = useLoad(() => (orgId ? authGet<PlayerListItem[]>(`/players?orgId=${orgId}`) : Promise.resolve([])), [orgId]);
  const squad = useLoad(() => (teamId ? authGet<SquadPlayer[]>(`/tournaments/${tournamentId}/teams/${teamId}/squad`) : Promise.resolve([])), [tournamentId, teamId]);
  const [playerId, setPlayerId] = useState("");
  const [captain, setCaptain] = useState(false);
  const [keeper, setKeeper] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  async function remove(pid: string) {
    setErr(null);
    try { await authSend(`/tournaments/${tournamentId}/teams/${teamId}/squad/${pid}`, "DELETE"); squad.reload(); }
    catch (e) { setErr(e instanceof Error ? e.message : String(e)); }
  }

  if (teams.length === 0) return <p className="muted">Add a team first.</p>;
  return (
    <>
      <label>Team
        <select value={teamId} onChange={(e) => setTeam(e.target.value)}>
          {teams.map(([tid, n]) => <option key={tid} value={tid}>{n}</option>)}
        </select>
      </label>
      <State loading={squad.loading} error={squad.error}>
        <ul>
          {squad.data?.map((p) => (
            <li key={p.playerId}>
              <span className="mono">{p.playerId.slice(0, 8)}</span>{p.captain ? " (c)" : ""}{p.wicketKeeper ? " (wk)" : ""}{" "}
              <button className="secondary" onClick={() => remove(p.playerId)}>Remove</button>
            </li>
          ))}
        </ul>
      </State>
      {err && <p className="error" role="alert">{err}</p>}
      <Form submit="Add to squad" onSubmit={async () => {
        await authSend(`/tournaments/${tournamentId}/teams/${teamId}/squad`, "POST", { ...playerRef(playerId), captain, wicketKeeper: keeper });
        setPlayerId("");
        squad.reload();
      }}>
        <label>Players from
          <select value={orgId} onChange={(e) => { setPickOrg(e.target.value); setPlayerId(""); }}>
            {orgs.map((o) => <option key={o.id} value={o.id}>{o.name}</option>)}
          </select>
        </label>
        <label>Player
          <select value={playerId} onChange={(e) => setPlayerId(e.target.value)} required>
            <option value="" disabled>Select a player…</option>
            {pool.data?.map((p) => <option key={p.id} value={p.id}>{p.fullName} ({p.playerCode})</option>)}
          </select>
        </label>
        {pool.data?.length === 0 && <p className="muted">This organisation has no players yet. Register them on the organisation page, Players tab.</p>}
        <label><input type="checkbox" checked={captain} onChange={(e) => setCaptain(e.target.checked)} /> Captain</label>
        <label><input type="checkbox" checked={keeper} onChange={(e) => setKeeper(e.target.checked)} /> Wicket-keeper</label>
        <p className="muted">The server checks eligibility (KYC, age group, one team per tournament) and says why if a player is refused.</p>
      </Form>
    </>
  );
}

function AddMatch({ tournamentId, teams, myId, onAdded }: { tournamentId: string; teams: [string, string][]; myId: string; onAdded: () => void }) {
  const [home, setHome] = useState("");
  const [away, setAway] = useState("");
  const [start, setStart] = useState("");
  const [me, setMe] = useState(true);
  if (teams.length < 2) return <p className="muted">A match needs two teams.</p>;
  return (
    <Form submit="Add match" onSubmit={async () => {
      await authSend(`/tournaments/${tournamentId}/matches`, "POST", {
        homeTeamId: home || teams[0][0], awayTeamId: away || teams[1][0], scheduledStart: new Date(start).toISOString(),
        assignedScorerId: me ? myId : undefined });
      onAdded();
    }}>
      <label>Home
        <select value={home || teams[0][0]} onChange={(e) => setHome(e.target.value)}>{teams.map(([i, n]) => <option key={i} value={i}>{n}</option>)}</select>
      </label>
      <label>Away
        <select value={away || teams[1][0]} onChange={(e) => setAway(e.target.value)}>{teams.map(([i, n]) => <option key={i} value={i}>{n}</option>)}</select>
      </label>
      <label>Start<input type="datetime-local" value={start} onChange={(e) => setStart(e.target.value)} required /></label>
      <label><input type="checkbox" checked={me} onChange={(e) => setMe(e.target.checked)} /> I will score this match</label>
    </Form>
  );
}
