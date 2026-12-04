import { useState } from "react";
import { Link } from "react-router-dom";
import { publicGet } from "../api";
import { State } from "../components";
import { dateOnly, label } from "../format";
import { useLoad } from "../hooks";
import type { Tournament } from "../types";
import { Empty, Status } from "../ui";

export default function Home() {
  const { data, error, loading } = useLoad(() => publicGet<Tournament[]>("/public/tournaments"), []);
  const [search, setSearch] = useState("");
  const [status, setStatus] = useState("");
  const statuses = [...new Set((data ?? []).map((t) => t.status))];
  const shown = (data ?? []).filter((t) => (!status || t.status === status) && t.name.toLowerCase().includes(search.trim().toLowerCase()));
  return (
    <section>
      <div className="hero">
        <h1>Tournaments</h1>
        <p>Fixtures, live scores and standings.</p>
        <input type="search" aria-label="Search tournaments" placeholder="Search tournaments" value={search} onChange={(e) => setSearch(e.target.value)} />
      </div>
      <State loading={loading} error={error}>
        {statuses.length > 1 && (
          <div className="toggles filters" role="group" aria-label="Filter by status">
            {["", ...statuses].map((s) => <button key={s} className="toggle" aria-pressed={status === s} onClick={() => setStatus(s)}>{s ? label(s) : "All"}</button>)}
          </div>
        )}
        {data?.length === 0 && <Empty title="No tournaments are published yet" />}
        {!!data?.length && shown.length === 0 && <Empty title="Nothing matches"><span>Try another name or filter.</span></Empty>}
        <ul className="cards">
          {shown.map((t) => (
            <li key={t.id}>
              <Link to={`/tournaments/${t.id}`}>
                <span><Status value={t.status} /></span>
                <strong>{t.name}</strong>
                <span className="muted">{label(t.competitionLevel)} · {label(t.ageGroup)} · {label(t.format)}</span>
                {t.startDate && <span className="muted">{dateOnly(t.startDate)}{t.endDate ? ` to ${dateOnly(t.endDate)}` : ""}</span>}
              </Link>
            </li>
          ))}
        </ul>
      </State>
    </section>
  );
}
