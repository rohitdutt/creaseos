import { useState, type FormEvent } from "react";
import { authSend, publicGet } from "../api";
import { State } from "../components";
import { dateTime, label } from "../format";
import { useLoad } from "../hooks";
import type { Notice } from "../types";

const CATEGORIES = ["CIRCULAR", "TRIAL", "FIXTURE_ALERT", "AGM", "NEWS"];
const AGES = ["", "U12", "U14", "U16", "U19", "U23", "SENIOR", "OPEN", "WOMEN_U19", "WOMEN_SENIOR"];

const toLocal = (iso: string | null): string => {
  if (!iso) return "";
  const d = new Date(iso);
  return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
};

export default function NoticeEditor({ orgId }: { orgId: string }) {
  const list = useLoad(() => publicGet<Notice[]>(`/public/notices?orgId=${orgId}&includeDescendants=false&limit=50`), [orgId]);
  const [editing, setEditing] = useState<Notice | null>(null);
  return (
    <>
      <State loading={list.loading} error={list.error}>
        {list.data?.length === 0 && <p className="muted">No notices yet.</p>}
        <ul>
          {list.data?.map((n) => (
            <li key={n.id}>
              <strong>{n.title}</strong> <span className="muted">{label(n.category)} · {dateTime(n.publishedAt)}</span>{" "}
              <button className="secondary" onClick={() => setEditing(n)}>Edit</button>
            </li>
          ))}
        </ul>
      </State>
      <h2>{editing ? "Edit notice" : "New notice"}</h2>
      <NoticeForm key={editing?.id ?? "new"} orgId={orgId} notice={editing} onDone={() => { setEditing(null); list.reload(); }} onCancel={() => setEditing(null)} />
    </>
  );
}

function NoticeForm({ orgId, notice, onDone, onCancel }: { orgId: string; notice: Notice | null; onDone: () => void; onCancel: () => void }) {
  const [title, setTitle] = useState(notice?.title ?? "");
  const [body, setBody] = useState(notice?.body ?? "");
  const [category, setCategory] = useState(notice?.category ?? "CIRCULAR");
  const [age, setAge] = useState(notice?.targetAgeGroup ?? "");
  const [start, setStart] = useState(toLocal(notice?.eventStart ?? null));
  const [end, setEnd] = useState(toLocal(notice?.eventEnd ?? null));
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const payload = {
      title, body, category, targetAgeGroup: age || undefined,
      eventStart: start ? new Date(start).toISOString() : undefined, eventEnd: end ? new Date(end).toISOString() : undefined,
    };
    try {
      if (notice) await authSend(`/notices/${notice.id}`, "PUT", { ...payload, version: notice.version });
      else await authSend("/notices", "POST", { ...payload, orgId });
      onDone();
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit}>
      <label>Title<input value={title} onChange={(e) => setTitle(e.target.value)} required maxLength={250} /></label>
      <label>Body<textarea value={body} onChange={(e) => setBody(e.target.value)} required rows={6} maxLength={20000} /></label>
      <label>Category
        <select value={category} onChange={(e) => setCategory(e.target.value)}>{CATEGORIES.map((c) => <option key={c} value={c}>{label(c)}</option>)}</select>
      </label>
      <label>For age group (optional)
        <select value={age} onChange={(e) => setAge(e.target.value)}>{AGES.map((a) => <option key={a} value={a}>{a ? label(a) : "Everyone"}</option>)}</select>
      </label>
      <label>Event starts (adds it to the calendar)<input type="datetime-local" value={start} onChange={(e) => setStart(e.target.value)} /></label>
      <label>Event ends<input type="datetime-local" value={end} onChange={(e) => setEnd(e.target.value)} /></label>
      {error && <p className="error" role="alert">{error}</p>}
      <div>
        <button disabled={busy}>{notice ? "Save changes" : "Publish notice"}</button>{" "}
        {notice && <button type="button" className="secondary" onClick={onCancel}>Cancel</button>}
      </div>
    </form>
  );
}
