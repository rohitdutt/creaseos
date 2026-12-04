import { useEffect, useState } from "react";
import { authGet, authSend } from "./api";
import { useLoad } from "./hooks";
import type { Season } from "./types";
import { ErrorText, Field, useAction } from "./ui";

export const useSeasons = (orgId: string) =>
  useLoad(() => (orgId ? authGet<Season[]>(`/orgs/${orgId}/seasons?includeParents=true`) : Promise.resolve([] as Season[])), [orgId]);

/** Season picker that is never a dead end: with no season to choose, one can be created here. */
export function SeasonField({ orgId, seasons, value, onChange, error }: { orgId: string; seasons: ReturnType<typeof useSeasons>; value: string; onChange: (id: string) => void; error?: string }) {
  const [s, setS] = useState({ name: "", startDate: "", endDate: "", ageCutoffDate: "" });
  const action = useAction();
  const first = seasons.data?.find((x) => x.active)?.id ?? seasons.data?.[0]?.id;
  useEffect(() => { if (!value && first) onChange(first); }, [value, first, onChange]);

  if (seasons.loading) return <p className="muted">Loading seasons…</p>;
  if (seasons.error) return <ErrorText message={seasons.error} />;
  if (!seasons.data?.length) {
    const input = (k: keyof typeof s, text: string, type: string, hint?: string) => (
      <Field label={text} hint={hint}>{(p) => <input {...p} type={type} value={s[k]} onChange={(e) => setS({ ...s, [k]: e.target.value })} />}</Field>
    );
    return (
      <fieldset className="inline-create">
        <legend>Create the first season</legend>
        <p className="muted">There is no season for this organisation or the ones above it.</p>
        <div className="grid2">
          {input("name", "Name", "text", "Like 2026-27")}
          {input("ageCutoffDate", "Age cut-off date", "date", "Ages are counted on this day")}
          {input("startDate", "Starts", "date")}
          {input("endDate", "Ends", "date")}
        </div>
        {error && <small className="error" role="alert">{error}</small>}
        <ErrorText message={action.error} />
        <button type="button" className="secondary" disabled={action.busy || Object.values(s).some((v) => !v)}
          onClick={() => action.run(async () => { await authSend(`/orgs/${orgId}/seasons`, "POST", { ...s, active: true }); seasons.reload(); })}>
          Create season
        </button>
      </fieldset>
    );
  }
  return (
    <Field label="Season" error={error}>
      {(p) => <select {...p} value={value} onChange={(e) => onChange(e.target.value)}>{seasons.data!.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}</select>}
    </Field>
  );
}
