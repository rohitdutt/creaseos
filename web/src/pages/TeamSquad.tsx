import { useState, type FormEvent } from "react";
import { Link, useParams } from "react-router-dom";
import { authGet, authSend } from "../api";
import { State } from "../components";
import { ageEligible, kycSatisfies, tierFor, useOrgs } from "../domain";
import { label } from "../format";
import { useLoad } from "../hooks";
import { useSeasons } from "../SeasonField";
import type { PlayerListItem, Roster, SquadPlayer, TeamSummary, Tournament } from "../types";
import { Empty, ErrorText, Field, Icon, PageHeader, Status, useAction } from "../ui";

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export default function TeamSquad() {
  const { id = "", teamId = "" } = useParams();
  const t = useLoad(() => authGet<Tournament>(`/tournaments/${id}`), [id]);
  const teams = useLoad(() => authGet<TeamSummary[]>(`/tournaments/${id}/teams`), [id]);
  const team = teams.data?.find((x) => x.id === teamId);
  const orgId = team?.representingOrgId ?? "";
  const squad = useLoad(() => authGet<SquadPlayer[]>(`/tournaments/${id}/teams/${teamId}/squad`), [id, teamId]);
  const players = useLoad(() => (orgId ? authGet<PlayerListItem[]>(`/players?orgId=${orgId}`) : Promise.resolve([] as PlayerListItem[])), [orgId]);
  // Only used for hints, so a viewer who may not read rosters simply gets none.
  const rosters = useLoad(() => (orgId ? authGet<Roster[]>(`/rosters?orgId=${orgId}`).catch(() => null) : Promise.resolve(null)), [orgId]);
  const seasons = useSeasons(orgId);
  const orgs = useOrgs();
  const [search, setSearch] = useState("");
  const [code, setCode] = useState("");
  const action = useAction();
  const [failed, setFailed] = useState("");
  const [added, setAdded] = useState("");

  if (!t.data || !teams.data) return <State loading={t.loading || teams.loading} error={t.error ?? teams.error}>{null}</State>;
  if (!team) return <Empty title="Team not found"><Link to={`/admin/tournaments/${id}`}>Back to the tournament</Link></Empty>;

  const tour = t.data;
  const org = orgs.data?.find((o) => o.id === orgId);
  const season = seasons.data?.find((s) => s.id === tour.seasonId);
  const members = squad.data ?? [];
  const inSquad = new Set(members.map((m) => m.playerId));
  const max = tour.squadRules.max_squad_size;
  const closed = tour.status === "COMPLETED" || tour.status === "ARCHIVED";
  const removable = tour.status === "DRAFT" || tour.status === "REGISTRATION_OPEN";
  const full = members.length >= max;

  /** Reasons the server is likely to refuse this player. */
  function blockers(p: PlayerListItem): string[] {
    const out: string[] = [];
    if (!kycSatisfies(tour.kycPolicy, p.kycStatus)) out.push("needs verification");
    if (season && !ageEligible(tour.ageGroup, p.dateOfBirth, p.gender, season.ageCutoffDate)) out.push("not eligible by age");
    if (rosters.data && season && org && !rosters.data.some((r) => r.playerId === p.id && r.status === "APPROVED" && r.seasonLabel === season.name
      && r.affiliationTier === tierFor(org.orgType) && (tour.ageGroup === "OPEN" || r.ageGroup === tour.ageGroup))) out.push(`no approved ${season.name} roster entry`);
    return out;
  }

  const matches = (players.data ?? [])
    .filter((p) => !inSquad.has(p.id) && `${p.fullName} ${p.playerCode}`.toLowerCase().includes(search.trim().toLowerCase()))
    .map((p) => ({ p, why: blockers(p) }))
    .sort((a, b) => a.why.length - b.why.length);

  async function add(ref: { playerId: string } | { playerCode: string }, key: string, extra: { captain?: boolean; wicketKeeper?: boolean }) {
    setFailed(key);
    setAdded("");
    const ok = await action.run(async () => {
      const m = await authSend<SquadPlayer>(`/tournaments/${id}/teams/${teamId}/squad`, "POST", { ...ref, ...extra });
      setAdded(`${m.playerName ?? "Player"} added to the squad.`);
      squad.reload();
    });
    if (ok) { setFailed(""); setCode(""); }
  }

  function byCode(e: FormEvent) {
    e.preventDefault();
    const v = code.trim();
    if (v) void add(UUID_RE.test(v) ? { playerId: v } : { playerCode: v }, "code", {});
  }

  return (
    <>
      <PageHeader back={{ to: `/admin/tournaments/${id}`, label: tour.name }} title={team.teamName}
        meta={<>{team.representingOrgName}{team.groupName ? ` · Group ${team.groupName}` : ""} · {label(tour.ageGroup)}</>} />
      <p role="status" className="sr-only">{added}</p>
      <div className="split">
        <section className="panel" aria-labelledby="squad-h">
          <h2 id="squad-h">Squad <span className="muted">{members.length} of {max}</span></h2>
          <meter min={0} max={max} value={members.length} aria-hidden="true" />
          <State loading={squad.loading && !squad.data} error={squad.error}>
            {members.length === 0 && <Empty title="No players yet"><span>A side needs {tour.squadRules.players_per_side} players.</span></Empty>}
            <ul className="rows">
              {members.map((m) => (
                <li key={m.playerId}>
                  <span>
                    <strong>{m.playerName ?? m.playerCode}</strong>
                    <small className="muted">{m.playerCode}{m.captain ? " · Captain" : ""}{m.wicketKeeper ? " · Wicket-keeper" : ""}</small>
                  </span>
                  {removable && <button className="secondary" disabled={action.busy} aria-label={`Remove ${m.playerName}`}
                    onClick={() => { if (window.confirm(`Remove ${m.playerName} from the squad?`)) { setFailed("squad"); void action.run(async () => { await authSend(`/tournaments/${id}/teams/${teamId}/squad/${m.playerId}`, "DELETE"); squad.reload(); }); } }}>Remove</button>}
                </li>
              ))}
            </ul>
            {failed === "squad" && <ErrorText message={action.error} />}
            {!removable && members.length > 0 && <p className="muted">Squads lock once the tournament starts.</p>}
          </State>
        </section>

        {!closed && (
          <section className="panel" aria-labelledby="add-h">
            <div className="toolbar"><h2 id="add-h">Add players</h2><Link className="button secondary" to={`/admin/orgs/${orgId}/players/new`}><Icon name="plus" />Register player</Link></div>
            {full && <p className="alert">The squad is full.</p>}
            <Field label="Search by name or code">{(p) => <input {...p} type="search" value={search} onChange={(e) => setSearch(e.target.value)} />}</Field>
            {players.error ? <p className="muted">You cannot browse this organisation's players. Add them by player code below.</p> : (
              <State loading={players.loading} error={null}>
                {matches.length === 0 && <p className="muted">{search ? "No player matches that search." : "No more players registered here."}</p>}
                <ul className="rows scroll">
                  {matches.map(({ p, why }) => (
                    <li key={p.id}>
                      <span>
                        <strong>{p.fullName}</strong>
                        <small className="muted">{p.playerCode} <Status value={p.kycStatus} /></small>
                        {why.length > 0 && <small className="warn">May be refused: {why.join(", ")}. <Link to={`/admin/orgs/${orgId}/players/${p.id}`}>Fix</Link></small>}
                        {failed === p.id && <ErrorText message={action.error} />}
                      </span>
                      <span className="actions">
                        <button disabled={action.busy || full} onClick={() => add({ playerId: p.id }, p.id, { wicketKeeper: p.wicketKeeper })} aria-label={`Add ${p.fullName}`}>Add</button>
                        <button className="secondary" disabled={action.busy || full} onClick={() => add({ playerId: p.id }, p.id, { captain: true, wicketKeeper: p.wicketKeeper })} aria-label={`Add ${p.fullName} as captain`}>As captain</button>
                      </span>
                    </li>
                  ))}
                </ul>
              </State>
            )}
            <form onSubmit={byCode} className="inline">
              <Field label="Or add by player code">{(p) => <input {...p} value={code} maxLength={36} placeholder="MP-2026-000142" onChange={(e) => setCode(e.target.value)} />}</Field>
              <button className="secondary" disabled={action.busy || full || !code.trim()}>Add</button>
            </form>
            {failed === "code" && <ErrorText message={action.error} />}
          </section>
        )}
      </div>
    </>
  );
}
