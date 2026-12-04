import { useState } from "react";
import { Link } from "react-router-dom";
import { authGet } from "../api";
import { State } from "../components";
import { label } from "../format";
import { useLoad } from "../hooks";
import type { PlayerListItem } from "../types";
import { Empty, Field, Icon, Status } from "../ui";

export function PlayersTab({ orgId }: { orgId: string }) {
  const list = useLoad(() => authGet<PlayerListItem[]>(`/players?orgId=${orgId}`), [orgId]);
  const [search, setSearch] = useState("");
  const shown = (list.data ?? []).filter((p) => `${p.fullName} ${p.playerCode}`.toLowerCase().includes(search.trim().toLowerCase()));
  return (
    <State loading={list.loading} error={list.error}>
      <div className="toolbar"><h2>Players</h2><Link className="button" to={`/admin/orgs/${orgId}/players/new`}><Icon name="plus" />Register player</Link></div>
      {list.data?.length === 0 ? <Empty title="No players yet"><span>Register a player, verify their documents, then add them to a season.</span></Empty> : (
        <>
          <Field label="Search by name or code">{(p) => <input {...p} type="search" value={search} onChange={(e) => setSearch(e.target.value)} />}</Field>
          {list.data?.length === 200 && <p className="muted">Showing the first 200 players.</p>}
          {shown.length === 0 && <p className="muted">No player matches that search.</p>}
          <ul className="rows">
            {shown.map((p) => (
              <li key={p.id}>
                <span><Link to={`/admin/orgs/${orgId}/players/${p.id}`}><strong>{p.fullName}</strong></Link><small className="muted">{p.playerCode} · {label(p.gender)} · born {p.dateOfBirth}</small></span>
                <Status value={p.kycStatus} />
              </li>
            ))}
          </ul>
        </>
      )}
    </State>
  );
}
