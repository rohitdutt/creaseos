import { useState } from "react";
import { authGet, authSend } from "../api";
import { State } from "../components";
import { label } from "../format";
import { useLoad } from "../hooks";
import type { OrgNode, PlayerListItem, Season } from "../types";
import { AGES, Form, Select } from "./AdminTournament";

const GENDERS = ["MALE", "FEMALE", "OTHER"];
const DOC_TYPES = ["SCHOOL_ID_CARD", "SCHOOL_BONAFIDE", "BIRTH_CERT", "AADHAAR", "TW3_BONE_TEST", "TRANSFER_NOC"];
const KYC_ACTIONS: [string, string][] = [
  ["SUBMIT_FOR_REVIEW", "Submit for review"],
  ["APPROVE_BASIC", "Approve (school ID)"],
  ["APPROVE_STRICT", "Approve (association KYC)"],
];

/** The roster tier an organisation can put players forward in (mirrors the server's AffiliationTier). */
function tierFor(orgType: string): string {
  if (["SCHOOL", "COLLEGE"].includes(orgType)) return "SCHOOL";
  if (["CLUB", "ACADEMY", "CORPORATE"].includes(orgType)) return "CLUB";
  if (["DIVISION", "DISTRICT"].includes(orgType)) return "DIVISION_REP";
  return "STATE_REP";
}

async function sha256Hex(file: File): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", await file.arrayBuffer());
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

/** Register players for an organisation, then take them through KYC and into the roster, ready to be picked for a squad. */
export default function PlayersTab({ orgId }: { orgId: string }) {
  const players = useLoad(() => authGet<PlayerListItem[]>(`/players?orgId=${orgId}`), [orgId]);
  const orgs = useLoad(() => authGet<OrgNode[]>("/orgs/tree"), []);
  const orgType = findOrg(orgs.data ?? [], orgId)?.orgType ?? "";

  return (
    <>
      <h2>Register a player</h2>
      <Register orgId={orgId} onDone={players.reload} />

      <h2>Players</h2>
      <State loading={players.loading} error={players.error}>
        {players.data?.length === 0 && <p className="muted">No players yet. Register one above.</p>}
        {players.data?.map((p) => (
          <details key={p.id}>
            <summary>
              <strong>{p.fullName}</strong> <span className="mono">{p.playerCode}</span>{" "}
              <span className="muted">{label(p.gender)} · born {p.dateOfBirth} · KYC {label(p.kycStatus)}</span>
            </summary>
            <PlayerActions player={p} orgId={orgId} orgType={orgType} onChanged={players.reload} />
          </details>
        ))}
      </State>
    </>
  );
}

function findOrg(nodes: OrgNode[], id: string): OrgNode | undefined {
  for (const n of nodes) {
    if (n.id === id) return n;
    const hit = findOrg(n.children, id);
    if (hit) return hit;
  }
  return undefined;
}

function Register({ orgId, onDone }: { orgId: string; onDone: () => void }) {
  const [f, setF] = useState({ fullName: "", phone: "+91", email: "", dateOfBirth: "", gender: "MALE", aadhaar: "" });
  const [done, setDone] = useState<string | null>(null);
  const set = (k: keyof typeof f) => (v: string) => setF((x) => ({ ...x, [k]: v }));
  return (
    <Form submit="Register player" onSubmit={async () => {
      setDone(null);
      const p = await authSend<{ playerCode: string }>("/players", "POST", {
        orgId, fullName: f.fullName, phone: f.phone, email: f.email || undefined, dateOfBirth: f.dateOfBirth,
        gender: f.gender, aadhaar: f.aadhaar || undefined });
      setDone(`Registered. Player code ${p.playerCode}.`);
      setF({ ...f, fullName: "", phone: "+91", email: "", dateOfBirth: "", aadhaar: "" });
      onDone();
    }}>
      <label>Full name<input value={f.fullName} onChange={(e) => set("fullName")(e.target.value)} required maxLength={150} /></label>
      <label>Phone (with country code)<input value={f.phone} onChange={(e) => set("phone")(e.target.value)} required pattern="\+[1-9][0-9]{6,14}" title="e.g. +919826000000" /></label>
      <label>Email (optional)<input type="email" value={f.email} onChange={(e) => set("email")(e.target.value)} /></label>
      <label>Date of birth<input type="date" value={f.dateOfBirth} onChange={(e) => set("dateOfBirth")(e.target.value)} required /></label>
      <Select name="Gender" value={f.gender} onChange={set("gender")} options={GENDERS} />
      <label>Aadhaar (optional, needed for association KYC)<input value={f.aadhaar} onChange={(e) => set("aadhaar")(e.target.value)} pattern="[2-9][0-9]{11}" title="12 digits" inputMode="numeric" /></label>
      {done && <p role="status">{done}</p>}
    </Form>
  );
}

function PlayerActions({ player, orgId, orgType, onChanged }: {
  player: PlayerListItem; orgId: string; orgType: string; onChanged: () => void;
}) {
  const seasons = useLoad(() => authGet<Season[]>(`/orgs/${orgId}/seasons`), [orgId]);
  const [msg, setMsg] = useState<string | null>(null);
  const [docType, setDocType] = useState(DOC_TYPES[0]);
  const [file, setFile] = useState<File | null>(null);
  const [season, setSeason] = useState("");
  const [age, setAge] = useState("OPEN");
  const [busy, setBusy] = useState(false);

  async function run(fn: () => Promise<string>) {
    setBusy(true);
    setMsg(null);
    try { setMsg(await fn()); onChanged(); }
    catch (e) { setMsg(e instanceof Error ? e.message : String(e)); }
    finally { setBusy(false); }
  }

  const upload = () => run(async () => {
    if (!file) throw new Error("Choose a file first");
    const up = await authSend<{ uploadUrl: string; method: string; headers: Record<string, string> }>(
      `/players/${player.id}/documents/presign-upload`, "POST",
      { docType, mimeType: file.type || "application/octet-stream", fileSizeBytes: file.size, sha256: await sha256Hex(file) });
    const res = await fetch(up.uploadUrl, { method: up.method, headers: up.headers, body: file });
    if (!res.ok) throw new Error(`Upload to storage failed (${res.status})`);
    return "Document uploaded.";
  });

  const kyc = (action: string) => run(async () => {
    await authSend(`/players/${player.id}/kyc`, "PATCH", { action });
    return "KYC updated.";
  });

  const roster = () => run(async () => {
    await authSend("/rosters/submit", "POST", {
      playerId: player.id, memberOrgId: orgId, affiliationTier: tierFor(orgType),
      seasonId: season || seasons.data?.[0]?.id, ageGroup: age });
    return "Roster entry submitted. Approve it on the Rosters tab.";
  });

  return (
    <div>
      <h3>KYC</h3>
      <p className="muted">Tournaments need KYC: school ID for school events, association KYC for club and association events.</p>
      <p>
        <select value={docType} onChange={(e) => setDocType(e.target.value)} aria-label="Document type">
          {DOC_TYPES.map((d) => <option key={d} value={d}>{label(d)}</option>)}
        </select>{" "}
        <input type="file" accept="image/*,application/pdf" onChange={(e) => setFile(e.target.files?.[0] ?? null)} aria-label="Document file" />{" "}
        <button type="button" disabled={busy} onClick={upload}>Upload document</button>
      </p>
      <p>{KYC_ACTIONS.map(([a, t]) => <button key={a} type="button" className="secondary" disabled={busy} onClick={() => kyc(a)}>{t}</button>)}</p>

      <h3>Roster</h3>
      <p className="muted">A player must be on the approved roster of the team's organisation before they can be added to a squad.</p>
      <p>
        <select value={season || seasons.data?.[0]?.id || ""} onChange={(e) => setSeason(e.target.value)} aria-label="Season">
          {seasons.data?.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
        </select>{" "}
        <select value={age} onChange={(e) => setAge(e.target.value)} aria-label="Age group">
          {AGES.map((a) => <option key={a} value={a}>{label(a)}</option>)}
        </select>{" "}
        <button type="button" disabled={busy || !seasons.data?.length} onClick={roster}>Add to roster</button>
        {seasons.data?.length === 0 && <span className="muted"> Create a season for this organisation first.</span>}
      </p>
      {msg && <p role="status">{msg}</p>}
    </div>
  );
}
