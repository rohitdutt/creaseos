import { useState, type FormEvent } from "react";
import { Link, useParams } from "react-router-dom";
import { authGet, authSend } from "../api";
import { useAuth } from "../auth";
import { State } from "../components";
import { NEXT_STATUS } from "../domain";
import { dateOnly, dateTime, label } from "../format";
import { useLoad } from "../hooks";
import type { Fixture, TeamSummary, Tournament } from "../types";
import { Empty, ErrorText, Field, Icon, PageHeader, Status, useAction } from "../ui";

/** Used from the organisation page. */
export function TournamentsTab({ orgId }: { orgId: string }) {
  const list = useLoad(() => authGet<Tournament[]>(`/tournaments?orgId=${orgId}`), [orgId]);
  const create = <Link className="button" to={`/admin/orgs/${orgId}/tournaments/new`}><Icon name="plus" />New tournament</Link>;
  return (
    <State loading={list.loading} error={list.error}>
      <div className="toolbar"><h2>Tournaments</h2>{create}</div>
      {list.data?.length === 0 && <Empty title="No tournaments yet"><span>Create one, add teams, fill their squads, then schedule matches.</span></Empty>}
      <ul className="cards">
        {list.data?.map((t) => (
          <li key={t.id}>
            <Link to={`/admin/tournaments/${t.id}`}>
              <strong>{t.name}</strong>
              <span className="muted">{label(t.competitionLevel)} · {label(t.ageGroup)} · {label(t.format)}</span>
              {t.startDate && <span className="muted">Starts {dateOnly(t.startDate)}</span>}
              <span><Status value={t.status} /></span>
            </Link>
          </li>
        ))}
      </ul>
    </State>
  );
}

export default function AdminTournament() {
  const { id = "" } = useParams();
  const t = useLoad(() => authGet<Tournament>(`/tournaments/${id}`), [id]);
  const teams = useLoad(() => authGet<TeamSummary[]>(`/tournaments/${id}/teams`), [id]);
  const fixtures = useLoad(() => authGet<Fixture[]>(`/tournaments/${id}/fixtures`), [id]);
  const status = useAction();
  const data = t.data;

  if (!data) return <State loading={t.loading} error={t.error}>{null}</State>;

  const list = teams.data ?? [];
  const perSide = data.squadRules.players_per_side;
  const canAddTeams = data.status === "DRAFT" || data.status === "REGISTRATION_OPEN";
  const closed = data.status === "COMPLETED" || data.status === "ARCHIVED";
  const ready = list.filter((x) => x.squadSize >= perSide).length;
  const checklist: [string, string, boolean][] = [
    ["Add at least two teams", `${list.length} added`, list.length >= 2],
    ["Fill the squads", `${ready} of ${list.length} have ${perSide} or more players`, list.length >= 2 && ready === list.length],
    ["Schedule matches", `${fixtures.data?.length ?? 0} scheduled`, (fixtures.data?.length ?? 0) > 0],
    ["Publish", data.status === "DRAFT" ? "Still a private draft" : "Visible to the public", data.status !== "DRAFT"],
  ];
  const addTeam = <Link className="button" to={`/admin/tournaments/${id}/teams/new`}><Icon name="plus" />Add team</Link>;

  return (
    <>
      <PageHeader
        back={{ to: `/admin/orgs/${data.hostOrgId}?tab=tournaments`, label: "Tournaments" }}
        title={data.name}
        meta={<><Status value={data.status} /> {label(data.competitionLevel)} · {label(data.ageGroup)} · {label(data.format)}</>}
        actions={NEXT_STATUS[data.status]?.map((n, i) => (
          <button key={n.to} className={i ? "secondary" : ""} disabled={status.busy}
            onClick={() => { if (!n.confirm || window.confirm(n.confirm)) void status.run(async () => { await authSend(`/tournaments/${id}/status`, "PATCH", { status: n.to }); t.reload(); }); }}>
            {n.action}
          </button>
        ))}
      />
      <ErrorText message={status.error} />

      {!closed && (
        <ol className="checklist" aria-label="Setup progress">
          {checklist.map(([title, detail, done], i) => (
            <li key={title} className={done ? "done" : ""}>
              <span className="dot">{done ? <Icon name="check" /> : i + 1}</span>
              <span><strong>{title}</strong><small>{detail}<span className="sr-only">{done ? ", done" : ", not done"}</span></small></span>
            </li>
          ))}
        </ol>
      )}

      <div className="toolbar"><h2>Teams</h2>{canAddTeams && addTeam}</div>
      <State loading={teams.loading} error={teams.error}>
        {list.length === 0 && <Empty title="No teams yet">{canAddTeams && <span>Add the first team to start building squads.</span>}</Empty>}
        <ul className="cards">
          {list.map((x) => (
            <li key={x.id}>
              <Link to={`/admin/tournaments/${id}/teams/${x.id}`}>
                <strong>{x.teamName}</strong>
                <span className="muted">{x.representingOrgName}{x.groupName ? ` · Group ${x.groupName}` : ""}</span>
                <meter min={0} max={perSide} value={Math.min(x.squadSize, perSide)} aria-hidden="true" />
                <span>{x.squadSize} of {data.squadRules.max_squad_size} players{x.squadSize < perSide ? `, ${perSide - x.squadSize} more to field a side` : ""}</span>
              </Link>
            </li>
          ))}
        </ul>
      </State>

      <div className="toolbar"><h2>Matches</h2></div>
      <State loading={fixtures.loading} error={fixtures.error}>
        {fixtures.data?.length === 0 && <Empty title="No matches scheduled" />}
        <ul className="rows">
          {fixtures.data?.map((f) => (
            <li key={f.id}>
              <span><strong>{f.homeTeam} v {f.awayTeam}</strong><small className="muted">{dateTime(f.scheduledStart)}</small></span>
              <span className="actions">
                <Status value={f.status} />
                {data.status !== "DRAFT" && !closed && <Link className="button secondary" to={`/admin/tournaments/${id}/matches/${f.id}/score`}>Score</Link>}
              </span>
            </li>
          ))}
        </ul>
      </State>
      {!closed && (list.length >= 2
        ? <AddMatch tournamentId={id} teams={list} onAdded={fixtures.reload} />
        : <p className="muted">A match needs two teams.</p>)}
    </>
  );
}

function AddMatch({ tournamentId, teams, onAdded }: { tournamentId: string; teams: TeamSummary[]; onAdded: () => void }) {
  const { me } = useAuth();
  // The server only accepts a scorer who holds that role, so don't offer it to anyone else.
  const canScore = Boolean(me?.memberships.some((m) => m.role === "SCORER"));
  const [f, setF] = useState({ home: "", away: "", start: "", scorer: true });
  const [tried, setTried] = useState(false);
  const action = useAction();
  const errors = {
    home: !f.home ? "Choose the home team." : undefined,
    away: !f.away ? "Choose the away team." : f.away === f.home ? "A team cannot play itself." : undefined,
    start: !f.start ? "Choose a date and time." : undefined,
  };
  async function submit(e: FormEvent) {
    e.preventDefault();
    setTried(true);
    if (errors.home || errors.away || errors.start) return;
    const ok = await action.run(() => authSend(`/tournaments/${tournamentId}/matches`, "POST", {
      homeTeamId: f.home, awayTeamId: f.away, scheduledStart: new Date(f.start).toISOString(), assignedScorerId: canScore && f.scorer ? me?.user.id : undefined }));
    if (ok) { setF({ ...f, home: "", away: "", start: "" }); setTried(false); onAdded(); }
  }
  const team = (key: "home" | "away", text: string) => (
    <Field label={text} error={tried ? errors[key] : undefined}>
      {(p) => <select {...p} value={f[key]} onChange={(e) => setF({ ...f, [key]: e.target.value })}>
        <option value="">Choose a team</option>{teams.map((x) => <option key={x.id} value={x.id}>{x.teamName}</option>)}
      </select>}
    </Field>
  );
  return (
    <form className="panel" onSubmit={submit} noValidate>
      <h3>Schedule a match</h3>
      <div className="grid3">
        {team("home", "Home")}{team("away", "Away")}
        <Field label="Starts" error={tried ? errors.start : undefined}>{(p) => <input {...p} type="datetime-local" value={f.start} onChange={(e) => setF({ ...f, start: e.target.value })} />}</Field>
      </div>
      {canScore && <label className="check"><input type="checkbox" checked={f.scorer} onChange={(e) => setF({ ...f, scorer: e.target.checked })} /> I will score this match</label>}
      <ErrorText message={action.error} />
      <div><button disabled={action.busy}>{action.busy ? "Saving…" : "Schedule match"}</button></div>
    </form>
  );
}
