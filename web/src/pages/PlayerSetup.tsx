import { useCallback, useRef, useState, type FormEvent } from "react";
import { Link, useLocation, useParams, useSearchParams } from "react-router-dom";
import { authGet, authSend } from "../api";
import { State } from "../components";
import { AGES, DOC_TYPES, ageEligible, tierFor, useOrgs } from "../domain";
import { dateOnly, dateTime, label } from "../format";
import { useLoad } from "../hooks";
import { SeasonField, useSeasons } from "../SeasonField";
import type { Player, PlayerDocument, Roster } from "../types";
import { Choices, Empty, ErrorText, Field, PageHeader, Status, Stepper, useAction } from "../ui";

const MAX_BYTES = 5 * 1024 * 1024;
const TYPES = ["image/jpeg", "image/png", "application/pdf"];
const STEPS = ["documents", "verification", "roster"];

export default function PlayerSetup() {
  const { orgId = "", playerId = "" } = useParams();
  const justRegistered = Boolean((useLocation().state as { justRegistered?: boolean } | null)?.justRegistered);
  const [params, setParams] = useSearchParams();
  const player = useLoad(() => authGet<Player>(`/players/${playerId}`), [playerId]);
  const docs = useLoad(() => authGet<PlayerDocument[]>(`/players/${playerId}/documents`), [playerId]);
  const rosters = useLoad(() => authGet<Roster[]>(`/rosters?orgId=${orgId}`).then((l) => l.filter((r) => r.playerId === playerId)), [orgId, playerId]);
  const p = player.data;

  // Reloads keep the old data on screen, so only the very first load shows a spinner.
  if (!p) return <State loading={player.loading} error={player.error}>{null}</State>;

  const verified = p.kycStatus === "VERIFIED" || p.kycStatus === "BASIC_VERIFIED";
  const done = [Boolean(docs.data?.length), verified, Boolean(rosters.data?.some((r) => r.status === "APPROVED"))];
  const asked = STEPS.indexOf(params.get("step") ?? "");
  const current = asked >= 0 ? asked : 0;
  const go = (i: number) => setParams({ step: STEPS[i] }, { replace: true });
  const next = (i: number) => <div className="wizard-actions"><span /><button type="button" onClick={() => go(i)}>Continue to {STEPS[i]}</button></div>;

  return (
    <>
      <PageHeader back={{ to: `/admin/orgs/${orgId}?tab=players`, label: "Players" }} title={p.fullName}
        meta={<><Status value={p.kycStatus} /> <span className="mono">{p.playerCode}</span> · born {dateOnly(p.dateOfBirth)}</>}
        actions={<Link className="button secondary" to={`/admin/orgs/${orgId}/players/new`}>Register another</Link>} />
      {justRegistered && <p className="notice-good" role="status">Registered with code <strong>{p.playerCode}</strong>. Finish the three steps below so they can be picked in a squad.</p>}
      <div className="wizard">
        <Stepper titles={["Documents", "Verification", "Season roster"]} current={current} onSelect={go} done={(i) => done[i]} />
        <div className="panel">
          {current === 0 && <><Documents playerId={playerId} docs={docs} />{next(1)}</>}
          {current === 1 && <><Verification player={p} onChange={() => { player.reload(); docs.reload(); }} />{next(2)}</>}
          {current === 2 && <RosterStep orgId={orgId} player={p} rosters={rosters} onChange={() => { rosters.reload(); player.reload(); }} />}
        </div>
      </div>
    </>
  );
}

function Documents({ playerId, docs }: { playerId: string; docs: ReturnType<typeof useLoad<PlayerDocument[]>> }) {
  const [type, setType] = useState("SCHOOL_ID_CARD");
  const [file, setFile] = useState<File | null>(null);
  const input = useRef<HTMLInputElement>(null);
  const action = useAction();
  const problem = !file ? undefined : !TYPES.includes(file.type) ? "Only JPEG, PNG or PDF files are accepted."
    : file.size > MAX_BYTES ? "The file is larger than 5 MB." : undefined;

  async function upload(e: FormEvent) {
    e.preventDefault();
    if (!file || problem) return;
    const ok = await action.run(async () => {
      const digest = await crypto.subtle.digest("SHA-256", await file.arrayBuffer());
      const sha256 = [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
      const up = await authSend<{ uploadUrl: string; method: string; headers: Record<string, string> }>(
        `/players/${playerId}/documents/presign-upload`, "POST", { docType: type, mimeType: file.type, fileSizeBytes: file.size, sha256 });
      const res = await fetch(up.uploadUrl, { method: up.method, headers: up.headers, body: file }).catch(() => null);
      docs.reload();
      if (!res?.ok) throw new Error("The file did not reach document storage. Try again, or ask your administrator to check that storage is reachable from this browser.");
    });
    if (ok) { setFile(null); if (input.current) input.current.value = ""; }
  }

  return (
    <>
      <h2>Documents</h2>
      <p className="muted">School ID or bonafide gives basic verification. Aadhaar or birth certificate gives full verification.</p>
      <State loading={docs.loading && !docs.data} error={docs.error}>
        {docs.data?.length === 0 && <Empty title="Nothing uploaded yet" />}
        <ul className="rows">
          {docs.data?.map((d) => (
            <li key={d.id}><span><strong>{label(d.docType)}</strong><small className="muted">{dateTime(d.uploadedAt)} · {Math.ceil(d.fileSizeBytes / 1024)} KB</small></span>{d.verified && <Status value="VERIFIED" />}</li>
          ))}
        </ul>
      </State>
      <form onSubmit={upload}>
        <div className="grid2">
          <Field label="Document type">{(p) => <select {...p} value={type} onChange={(e) => setType(e.target.value)}>{DOC_TYPES.map((d) => <option key={d} value={d}>{label(d)}</option>)}</select>}</Field>
          <Field label="File" error={problem} hint="JPEG, PNG or PDF, up to 5 MB.">{(p) => <input {...p} ref={input} type="file" accept={TYPES.join(",")} onChange={(e) => setFile(e.target.files?.[0] ?? null)} />}</Field>
        </div>
        <ErrorText message={action.error} />
        <div><button className="secondary" disabled={!file || Boolean(problem) || action.busy}>{action.busy ? "Uploading…" : "Upload document"}</button></div>
      </form>
    </>
  );
}

function Verification({ player, onChange }: { player: Player; onChange: () => void }) {
  const action = useAction();
  const [reason, setReason] = useState("");
  const s = player.kycStatus;
  const send = (a: string, why?: string) => action.run(async () => { await authSend(`/players/${player.id}/kyc`, "PATCH", { action: a, reason: why }); setReason(""); onChange(); });
  const option = (a: string, title: string, detail: string, possible = true) => (
    <li><span><strong>{title}</strong><small className="muted">{detail}</small></span><button disabled={action.busy || !possible} onClick={() => send(a)}>{title}</button></li>
  );
  return (
    <>
      <h2>Verification</h2>
      <p>Current status: <Status value={s} /></p>
      {s === "REJECTED" && player.kycRejectionReason && <p className="alert">Rejected: {player.kycRejectionReason}</p>}
      {s === "VERIFIED" ? <p className="muted">Fully verified. Nothing more to do here.</p> : (
        <ul className="rows">
          {(s === "PENDING" || s === "UNDER_REVIEW" || s === "REJECTED") && option("APPROVE_BASIC", "Verify school ID", "Needs a school ID card or bonafide certificate.")}
          {option("APPROVE_STRICT", "Verify fully", player.aadhaarLast4 ? "Needs an Aadhaar or birth certificate document. Administrators only." : "Not possible: no Aadhaar number was recorded at registration.", Boolean(player.aadhaarLast4))}
          {s !== "UNDER_REVIEW" && option("SUBMIT_FOR_REVIEW", "Send for review", "Ask an administrator to check the documents.")}
        </ul>
      )}
      <details>
        <summary>Reject documents</summary>
        <Field label="Reason shown to the institution">{(p) => <input {...p} value={reason} maxLength={1000} onChange={(e) => setReason(e.target.value)} />}</Field>
        <button className="danger" disabled={!reason.trim() || action.busy} onClick={() => send("REJECT", reason.trim())}>Reject</button>
      </details>
      <ErrorText message={action.error} />
    </>
  );
}

function RosterStep({ orgId, player, rosters, onChange }: { orgId: string; player: Player; rosters: ReturnType<typeof useLoad<Roster[]>>; onChange: () => void }) {
  const orgs = useOrgs();
  const org = orgs.data?.find((o) => o.id === orgId);
  const seasons = useSeasons(orgId);
  const [seasonId, setSeasonId] = useState("");
  const setSeason = useCallback((v: string) => setSeasonId(v), []);
  const [age, setAge] = useState("");
  const action = useAction();
  const season = seasons.data?.find((s) => s.id === seasonId);
  const eligible = (g: string) => !season || ageEligible(g, player.dateOfBirth, player.gender, season.ageCutoffDate);

  return (
    <>
      <h2>Season roster</h2>
      <p className="muted">A player can be picked for {org?.name ?? "this organisation"} only with an approved entry for that season and age group.</p>
      <State loading={rosters.loading && !rosters.data} error={rosters.error}>
        <ul className="rows">
          {rosters.data?.map((r) => (
            <li key={r.id}>
              <span><strong>{r.seasonLabel} · {label(r.ageGroup)}</strong><small className="muted">{label(r.affiliationTier)}</small></span>
              <span className="actions">
                <Status value={r.status} />
                {(r.status === "SUBMITTED" || r.status === "PENDING") && <button disabled={action.busy} onClick={() => action.run(async () => { await authSend(`/rosters/${r.id}/approve`, "PATCH"); onChange(); })}>Approve</button>}
              </span>
            </li>
          ))}
        </ul>
      </State>
      <SeasonField orgId={orgId} seasons={seasons} value={seasonId} onChange={setSeason} />
      <Choices compact legend="Age group (greyed out ones do not fit their age)" options={AGES} value={age} onChange={setAge} disabled={(g) => !eligible(g)} />
      <ErrorText message={action.error} />
      <div>
        <button disabled={!org || !seasonId || !age || !eligible(age) || action.busy} onClick={() => action.run(async () => {
          await authSend("/rosters/submit", "POST", { playerId: player.id, memberOrgId: orgId, affiliationTier: tierFor(org!.orgType), seasonId, ageGroup: age });
          setAge("");
          onChange();
        })}>Add to season roster</button>
      </div>
    </>
  );
}
