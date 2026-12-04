import { useState } from "react";
import { Link, useParams } from "react-router-dom";
import { publicGet } from "../api";
import { AdminLink, Badge, State } from "../components";
import { dateTime, label, num } from "../format";
import { useLoad } from "../hooks";
import type { Fixture, Notice, StandingRow, Tournament } from "../types";

export default function TournamentPage() {
  const { id = "" } = useParams();
  const [tab, setTab] = useState<"fixtures" | "standings" | "notices">("fixtures");
  const list = useLoad(() => publicGet<Tournament[]>("/public/tournaments"), []);
  const t = list.data?.find((x) => x.id === id) ?? null;

  return (
    <section>
      <State loading={list.loading} error={list.error}>
        {!t ? <p className="error">Tournament not found.</p> : (
          <>
            <h1>{t.name}</h1>
            <p className="muted">{label(t.competitionLevel)} · {label(t.ageGroup)} · {label(t.format)} · {label(t.status)}</p>
            <AdminLink to={`/admin/tournaments/${id}`} text="Manage and score" />
            <div className="tabs" role="tablist">
              {(["fixtures", "standings", "notices"] as const).map((k) => (
                <button key={k} role="tab" aria-selected={tab === k} onClick={() => setTab(k)}>{label(k)}</button>
              ))}
            </div>
            {tab === "fixtures" && <Fixtures id={id} />}
            {tab === "standings" && <Standings id={id} />}
            {tab === "notices" && <Notices orgId={t.hostOrgId} />}
          </>
        )}
      </State>
    </section>
  );
}

function Fixtures({ id }: { id: string }) {
  const { data, error, loading } = useLoad(() => publicGet<Fixture[]>(`/public/tournaments/${id}/fixtures`), [id]);
  return (
    <State loading={loading} error={error}>
      {data?.length === 0 && <p className="muted">No fixtures yet.</p>}
      <ul className="cards">
        {data?.map((f) => (
          <li key={f.id}>
            <Link to={`/matches/${f.id}?t=${id}`}>
              <strong>{f.homeTeam} v {f.awayTeam}</strong>
              <span>{dateTime(f.scheduledStart)}{f.venue ? ` · ${f.venue}` : ""}{f.groupName ? ` · Group ${f.groupName}` : ""}</span>
              <span>
                <Badge text={label(f.status)} tone={f.status === "LIVE" ? "live" : f.status === "SCHEDULED" ? "plain" : "done"} />{" "}
                {f.resultSummary}
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </State>
  );
}

function Standings({ id }: { id: string }) {
  const { data, error, loading } = useLoad(() => publicGet<StandingRow[]>(`/public/tournaments/${id}/standings`), [id]);
  const groups = [...new Set((data ?? []).map((r) => r.group ?? ""))];
  return (
    <State loading={loading} error={error}>
      {data?.length === 0 && <p className="muted">No results yet.</p>}
      {groups.map((g) => (
        <div key={g} className="table-wrap">
          {g && <h3>Group {g}</h3>}
          <table>
            <thead>
              <tr><th>#</th><th>Team</th><th>P</th><th>W</th><th>L</th><th>T</th><th>D</th><th>NR</th><th>Pts</th><th>NRR</th></tr>
            </thead>
            <tbody>
              {data?.filter((r) => (r.group ?? "") === g).map((r) => (
                <tr key={r.teamId}>
                  <td>{r.rank}</td><td>{r.team}</td><td>{r.played}</td><td>{r.won}</td><td>{r.lost}</td><td>{r.tied}</td>
                  <td>{r.drawn}</td><td>{r.noResult}</td><td><strong>{num(r.points, 0)}</strong></td><td>{num(r.netRunRate)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ))}
    </State>
  );
}

function Notices({ orgId }: { orgId: string }) {
  const { data, error, loading } = useLoad(
    () => publicGet<Notice[]>(`/public/notices?orgId=${orgId}&includeDescendants=false&limit=20`), [orgId]);
  return (
    <State loading={loading} error={error}>
      {data?.length === 0 && <p className="muted">No notices.</p>}
      <p><a href={`/api/v1/public/notices/calendar.ics?orgId=${orgId}`}>Subscribe to the calendar (.ics)</a></p>
      {data?.map((n) => (
        <article key={n.id} className="notice">
          <h3>{n.title}</h3>
          <p className="muted">{label(n.category)} · {dateTime(n.publishedAt)}{n.eventStart ? ` · Event ${dateTime(n.eventStart)}` : ""}</p>
          <p className="pre">{n.body}</p>
        </article>
      ))}
    </State>
  );
}
