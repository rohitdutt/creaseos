import { useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { authSend } from "../api";
import { AGES, BALLS, FORMATS, KYC_POLICIES, LEVELS, strictKycRequired } from "../domain";
import { dateOnly, label } from "../format";
import { SeasonField, useSeasons } from "../SeasonField";
import type { Tournament } from "../types";
import { Choices, Field, PageHeader, Summary, Wizard, type Errors } from "../ui";

export default function TournamentNew() {
  const { orgId = "" } = useParams();
  const nav = useNavigate();
  const seasons = useSeasons(orgId);
  const [f, setF] = useState({ name: "", seasonId: "", level: "", age: "OPEN", format: "T20", ball: "LEATHER", overs: "", start: "", end: "", kyc: "BASIC_SCHOOL_ID" });
  const [setSeason] = useState(() => (seasonId: string) => setF((p) => ({ ...p, seasonId })));
  const set = (k: keyof typeof f) => (v: string) => setF((p) => ({ ...p, [k]: v }));
  const oversEditable = f.format === "CUSTOM_OVERS" || f.format === "ONE_DAY";
  const strict = f.level !== "" && strictKycRequired(f.level);
  const kyc = strict ? "STRICT_ASSOCIATION_KYC" : f.kyc;
  const season = seasons.data?.find((s) => s.id === f.seasonId);
  const back = `/admin/orgs/${orgId}?tab=tournaments`;

  const basics = () => {
    const e: Errors = {};
    if (!f.name.trim()) e.name = "Give the tournament a name.";
    if (!f.seasonId) e.season = "Choose or create a season.";
    if (!f.level) e.level = "Choose a competition level.";
    return e;
  };
  const play = () => {
    const e: Errors = {};
    const n = Number(f.overs);
    if (f.format === "CUSTOM_OVERS" && !f.overs) e.overs = "Enter the overs per innings.";
    else if (oversEditable && f.overs && !(Number.isInteger(n) && n >= 1 && n <= 90)) e.overs = "Overs must be a whole number from 1 to 90.";
    return e;
  };
  const dates = (): Errors => (f.start && f.end && f.end < f.start ? { end: "The end date is before the start date." } : {});

  async function create() {
    const t = await authSend<Tournament>("/tournaments", "POST", {
      hostOrgId: orgId, seasonId: f.seasonId, name: f.name.trim(), competitionLevel: f.level, ageGroup: f.age, format: f.format,
      ballType: f.ball, kycPolicy: kyc, oversPerInnings: oversEditable && f.overs ? Number(f.overs) : undefined,
      startDate: f.start || undefined, endDate: f.end || undefined,
    });
    nav(`/admin/tournaments/${t.id}`, { replace: true });
  }

  return (
    <>
      <PageHeader back={{ to: back, label: "Tournaments" }} title="New tournament" meta="It is saved as a draft. Nothing is public until you open registration or start it." />
      <Wizard cancelTo={back} finishLabel="Create draft" onFinish={create} steps={[
        { title: "Basics", validate: basics, render: (e) => (
          <>
            <Field label="Tournament name" error={e.name}>{(p) => <input {...p} value={f.name} maxLength={200} onChange={(x) => set("name")(x.target.value)} placeholder="Indore Inter-School U14 Cup" />}</Field>
            <SeasonField orgId={orgId} seasons={seasons} value={f.seasonId} onChange={setSeason} error={e.season} />
            <Choices legend="Competition level" options={LEVELS} value={f.level} onChange={set("level")} error={e.level} />
          </>
        ) },
        { title: "Format", validate: play, render: (e) => (
          <>
            <Choices legend="Match format" options={FORMATS} value={f.format} onChange={set("format")} />
            {oversEditable && (
              <Field label="Overs per innings" optional={f.format === "ONE_DAY"} error={e.overs} hint={f.format === "ONE_DAY" ? "Leave blank for 50." : undefined}>
                {(p) => <input {...p} className="short" type="number" inputMode="numeric" min={1} max={90} value={f.overs} onChange={(x) => set("overs")(x.target.value)} />}
              </Field>
            )}
            <Choices compact legend="Age group" options={AGES} value={f.age} onChange={set("age")} />
            <Choices compact legend="Ball" options={BALLS} value={f.ball} onChange={set("ball")} />
          </>
        ) },
        { title: "Dates and eligibility", validate: dates, render: (e) => (
          <>
            <div className="grid2">
              <Field label="Start date" optional>{(p) => <input {...p} type="date" value={f.start} onChange={(x) => set("start")(x.target.value)} />}</Field>
              <Field label="End date" optional error={e.end}>{(p) => <input {...p} type="date" min={f.start || undefined} value={f.end} onChange={(x) => set("end")(x.target.value)} />}</Field>
            </div>
            <Choices legend="Player verification" options={KYC_POLICIES} value={kyc} onChange={set("kyc")} disabled={(v) => strict && v !== kyc} />
            {strict && <p className="muted">{label(f.level)} competitions always require association KYC.</p>}
          </>
        ) },
        { title: "Review", render: (_, goTo) => (
          <Summary onEdit={goTo} rows={[
            ["Name", f.name, 0], ["Season", season?.name, 0], ["Level", f.level && label(f.level), 0],
            ["Format", `${label(f.format)}${oversEditable && f.overs ? `, ${f.overs} overs` : ""}`, 1],
            ["Age group", label(f.age), 1], ["Ball", label(f.ball), 1],
            ["Dates", [f.start && dateOnly(f.start), f.end && dateOnly(f.end)].filter(Boolean).join(" to "), 2],
            ["Verification", KYC_POLICIES.find((k) => k.value === kyc)?.title, 2],
          ]} />
        ) },
      ]} />
    </>
  );
}
