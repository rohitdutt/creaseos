import { useState } from "react";
import { Link, Navigate, Outlet, useLocation, useParams, useSearchParams } from "react-router-dom";
import { authGet, authSend, download } from "../api";
import { useAuth } from "../auth";
import { State } from "../components";
import { useOrgs } from "../domain";
import { label, rupees } from "../format";
import { useLoad } from "../hooks";
import type { Balances, OrgNode, Roster } from "../types";
import NoticeEditor from "./NoticeEditor";
import { TournamentsTab } from "./AdminTournament";
import { PlayersTab } from "./Players";
import { Empty, Icon, PageHeader, Status } from "../ui";

export function AdminLayout() {
  const { me, loading } = useAuth();
  const loc = useLocation();
  if (loading) return <p className="muted">Loading…</p>;
  if (!me) return <Navigate to="/login" state={{ from: loc.pathname }} replace />;
  return <Outlet />;
}

function Tree({ node, depth }: { node: OrgNode; depth: number }) {
  return (
    <li>
      <Link className="org" to={`/admin/orgs/${node.id}`}>
        <span className="avatar" aria-hidden="true">{node.name.charAt(0).toUpperCase()}</span>
        <span><strong>{node.name}</strong><small>{[label(node.orgType), node.city, node.status !== "ACTIVE" && label(node.status)].filter(Boolean).join(" · ")}</small></span>
        <Icon name="arrow" />
      </Link>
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

const TABS = ["players", "tournaments", "rosters", "notices", "finance"] as const;

export function OrgDetail() {
  const { orgId = "" } = useParams();
  const [params, setParams] = useSearchParams();
  const org = useOrgs().data?.find((o) => o.id === orgId);
  const tab = TABS.find((t) => t === params.get("tab")) ?? "players";
  return (
    <>
      <PageHeader back={{ to: "/admin", label: "Organisations" }} title={org?.name ?? "Organisation"}
        meta={org ? [label(org.orgType), org.city].filter(Boolean).join(" · ") : undefined} />
      <div className="tabs" role="group" aria-label="Sections">
        {TABS.map((k) => (
          <button key={k} aria-pressed={tab === k} onClick={() => setParams({ tab: k }, { replace: true })}>{label(k)}</button>
        ))}
      </div>
      {tab === "players" && <PlayersTab key={orgId} orgId={orgId} />}
      {tab === "tournaments" && <TournamentsTab key={orgId} orgId={orgId} />}
      {tab === "rosters" && <Rosters orgId={orgId} />}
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
      {data?.length === 0 && <Empty title="No roster entries"><span>Add a player to a season from their page in the Players tab.</span></Empty>}
      <div className="table-wrap" hidden={!data?.length}>
        <table>
          <thead><tr><th>Player</th><th>Tier</th><th>Season</th><th>Age group</th><th>Status</th><th></th></tr></thead>
          <tbody>
            {data?.map((r) => (
              <tr key={r.id}>
                <td><Link to={`/admin/orgs/${orgId}/players/${r.playerId}?step=roster`}>{r.playerName ?? r.playerCode}</Link><br /><small className="muted mono">{r.playerCode}</small></td><td>{label(r.affiliationTier)}</td><td>{r.seasonLabel}</td>
                <td>{label(r.ageGroup)}</td><td><Status value={r.status} /></td>
                <td>
                  {(r.status === "SUBMITTED" || r.status === "PENDING") && (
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
