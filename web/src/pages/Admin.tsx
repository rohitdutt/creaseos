import { useState } from "react";
import { Link, Navigate, Outlet, useLocation, useParams } from "react-router-dom";
import { authGet, authSend, download } from "../api";
import { useAuth } from "../auth";
import { State } from "../components";
import { label, rupees } from "../format";
import { useLoad } from "../hooks";
import type { Balances, OrgNode, Roster } from "../types";
import NoticeEditor from "./NoticeEditor";
import { TournamentsTab } from "./AdminTournament";
import PlayersTab from "./Players";

export function AdminLayout() {
  const { me, loading, logout } = useAuth();
  const loc = useLocation();
  if (loading) return <p className="muted">Loading…</p>;
  if (!me) return <Navigate to="/login" state={{ from: loc.pathname }} replace />;
  return (
    <section>
      <div className="adminbar">
        <span>{me.user.fullName}</span>
        <nav>
          <Link to="/admin">Organisations</Link>
          <button className="link" onClick={logout}>Sign out</button>
        </nav>
      </div>
      <Outlet />
    </section>
  );
}

function Tree({ node, depth }: { node: OrgNode; depth: number }) {
  return (
    <li>
      <Link to={`/admin/orgs/${node.id}`}>{node.name}</Link>{" "}
      <span className="muted">{label(node.orgType)} · {node.city ?? ""}{node.status !== "ACTIVE" ? ` · ${label(node.status)}` : ""}</span>
      {node.children.length > 0 && <ul>{node.children.map((c) => <Tree key={c.id} node={c} depth={depth + 1} />)}</ul>}
    </li>
  );
}

export function OrgTree() {
  const { me } = useAuth();
  const { data, error, loading } = useLoad(() => authGet<OrgNode[]>("/orgs/tree"), []);
  return (
    <>
      <h1>Organisations</h1>
      <p className="muted">Your roles: {me?.memberships.map((m) => `${label(m.role)} @ ${m.orgCode}`).join(", ") || "none"}</p>
      <State loading={loading} error={error}>
        {data?.length === 0 && <p className="muted">No organisations visible to you.</p>}
        <ul className="tree">{data?.map((n) => <Tree key={n.id} node={n} depth={0} />)}</ul>
      </State>
    </>
  );
}

export function OrgDetail() {
  const { orgId = "" } = useParams();
  const [tab, setTab] = useState<"players" | "rosters" | "tournaments" | "notices" | "finance">("rosters");
  return (
    <>
      <p><Link to="/admin">← Organisations</Link></p>
      <div className="tabs" role="tablist">
        {(["players", "rosters", "tournaments", "notices", "finance"] as const).map((k) => (
          <button key={k} role="tab" aria-selected={tab === k} onClick={() => setTab(k)}>{label(k)}</button>
        ))}
      </div>
      {tab === "players" && <PlayersTab orgId={orgId} />}
      {tab === "rosters" && <Rosters orgId={orgId} />}
      {tab === "tournaments" && <TournamentsTab orgId={orgId} />}
      {tab === "notices" && <NoticeEditor orgId={orgId} />}
      {tab === "finance" && <Finance orgId={orgId} />}
    </>
  );
}

function Rosters({ orgId }: { orgId: string }) {
  const { data, error, loading, reload } = useLoad(() => authGet<Roster[]>(`/rosters?orgId=${orgId}`), [orgId]);
  const [err, setErr] = useState<string | null>(null);

  async function act(id: string, action: "approve" | "reject") {
    setErr(null);
    try {
      await authSend(`/rosters/${id}/${action}`, "PATCH");
      reload();
    } catch (e) {
      setErr(e instanceof Error ? e.message : String(e));
    }
  }

  return (
    <State loading={loading} error={error}>
      {err && <p className="error" role="alert">{err}</p>}
      {data?.length === 0 && <p className="muted">No roster entries.</p>}
      <div className="table-wrap">
        <table>
          <thead><tr><th>Player</th><th>Tier</th><th>Season</th><th>Age group</th><th>Status</th><th></th></tr></thead>
          <tbody>
            {data?.map((r) => (
              <tr key={r.id}>
                <td className="mono">{r.playerId.slice(0, 8)}</td><td>{label(r.affiliationTier)}</td><td>{r.seasonLabel}</td>
                <td>{label(r.ageGroup)}</td><td>{label(r.status)}</td>
                <td>
                  {r.status === "PENDING" && (
                    <>
                      <button onClick={() => act(r.id, "approve")}>Approve</button>{" "}
                      <button className="secondary" onClick={() => act(r.id, "reject")}>Reject</button>
                    </>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </State>
  );
}

function Finance({ orgId }: { orgId: string }) {
  const { data, error, loading } = useLoad(() => authGet<Balances>(`/finance/ledger/balances?orgId=${orgId}`), [orgId]);
  const [err, setErr] = useState<string | null>(null);
  const balanced = data ? data.totalDebitPaise === data.totalCreditPaise : true;

  return (
    <State loading={loading} error={error}>
      {data && (
        <>
          <div className="table-wrap">
            <table>
              <thead><tr><th>Account</th><th>Type</th><th className="r">Debit</th><th className="r">Credit</th></tr></thead>
              <tbody>
                {data.accounts.map((a) => (
                  <tr key={a.account}><td>{a.account}</td><td>{label(a.type)}</td><td className="r">{rupees(a.debitPaise)}</td><td className="r">{rupees(a.creditPaise)}</td></tr>
                ))}
              </tbody>
              <tfoot>
                <tr><th colSpan={2}>Total</th><th className="r">{rupees(data.totalDebitPaise)}</th><th className="r">{rupees(data.totalCreditPaise)}</th></tr>
              </tfoot>
            </table>
          </div>
          {!balanced && <p className="error" role="alert">Debits and credits differ. Investigate before relying on these figures.</p>}
        </>
      )}
      {err && <p className="error" role="alert">{err}</p>}
      <button onClick={() => download(`/finance/ledger/export.csv?orgId=${orgId}`, "ledger.csv").catch((e: unknown) => setErr(e instanceof Error ? e.message : String(e)))}>
        Export ledger (CSV)
      </button>
    </State>
  );
}
