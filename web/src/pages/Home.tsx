import { Link } from "react-router-dom";
import { publicGet } from "../api";
import { State } from "../components";
import { dateOnly, label } from "../format";
import { useLoad } from "../hooks";
import type { Tournament } from "../types";

export default function Home() {
  const { data, error, loading } = useLoad(() => publicGet<Tournament[]>("/public/tournaments"), []);
  return (
    <section>
      <h1>Tournaments</h1>
      <State loading={loading} error={error}>
        {data && data.length === 0 && <p className="muted">No tournaments are published yet.</p>}
        <ul className="cards">
          {data?.map((t) => (
            <li key={t.id}>
              <Link to={`/tournaments/${t.id}`}>
                <strong>{t.name}</strong>
                <span>{label(t.competitionLevel)} · {label(t.ageGroup)} · {label(t.format)}</span>
                <span className="muted">{dateOnly(t.startDate)}{t.endDate ? ` to ${dateOnly(t.endDate)}` : ""}</span>
              </Link>
            </li>
          ))}
        </ul>
      </State>
    </section>
  );
}
