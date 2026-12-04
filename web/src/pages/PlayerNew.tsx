import { useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { authSend } from "../api";
import { useOrgs } from "../domain";
import { dateOnly, label } from "../format";
import type { Player } from "../types";
import { Choices, Field, PageHeader, Summary, Wizard, type Errors } from "../ui";

/** Accepts what people actually type: spaces, dashes, or a bare 10 digit Indian number. */
function e164(raw: string): string {
  const v = raw.replace(/[\s()-]/g, "");
  return /^[6-9]\d{9}$/.test(v) ? `+91${v}` : v;
}

export default function PlayerNew() {
  const { orgId = "" } = useParams();
  const nav = useNavigate();
  const org = useOrgs().data?.find((o) => o.id === orgId);
  const [f, setF] = useState({ name: "", dob: "", gender: "", phone: "", email: "", batting: "", bowling: "", keeper: false, aadhaar: "" });
  const set = (k: keyof typeof f) => (v: string) => setF((p) => ({ ...p, [k]: v }));
  const phone = e164(f.phone);
  const aadhaar = f.aadhaar.replace(/\s/g, "");
  const today = new Date().toISOString().slice(0, 10);
  const back = `/admin/orgs/${orgId}?tab=players`;

  const who = () => {
    const e: Errors = {};
    if (!f.name.trim()) e.name = "Enter the player's full name.";
    if (!f.dob) e.dob = "Enter the date of birth.";
    else if (f.dob >= today) e.dob = "The date of birth must be in the past.";
    if (!f.gender) e.gender = "Choose one.";
    return e;
  };
  const contact = () => {
    const e: Errors = {};
    if (!/^\+[1-9]\d{6,14}$/.test(phone)) e.phone = "Enter a 10 digit mobile number, or a full number starting with +.";
    if (f.email && !/^[^\s@]+@[^\s@]+$/.test(f.email.trim())) e.email = "This does not look like an email address.";
    if (aadhaar && !/^[2-9]\d{11}$/.test(aadhaar)) e.aadhaar = "Aadhaar has 12 digits and does not start with 0 or 1.";
    return e;
  };

  async function register() {
    const p = await authSend<Player>("/players", "POST", {
      orgId, fullName: f.name.trim(), phone, email: f.email.trim() || undefined, dateOfBirth: f.dob, gender: f.gender,
      battingStyle: f.batting || undefined, bowlingStyle: f.bowling.trim() || undefined, wicketKeeper: f.keeper, aadhaar: aadhaar || undefined,
    });
    nav(`/admin/orgs/${orgId}/players/${p.id}`, { replace: true, state: { justRegistered: true } });
  }

  return (
    <>
      <PageHeader back={{ to: back, label: "Players" }} title="Register a player" meta={org ? `Registering with ${org.name}` : undefined} />
      <Wizard cancelTo={back} finishLabel="Register player" onFinish={register} steps={[
        { title: "Who", validate: who, render: (e) => (
          <>
            <Field label="Full name" error={e.name} hint="As written on their ID document.">{(p) => <input {...p} autoComplete="off" value={f.name} maxLength={150} onChange={(x) => set("name")(x.target.value)} />}</Field>
            <Field label="Date of birth" error={e.dob}>{(p) => <input {...p} className="short" type="date" max={today} value={f.dob} onChange={(x) => set("dob")(x.target.value)} />}</Field>
            <Choices compact legend="Gender" options={["MALE", "FEMALE", "OTHER"]} value={f.gender} onChange={set("gender")} error={e.gender} />
          </>
        ) },
        { title: "Contact and ID", validate: contact, render: (e) => (
          <>
            <Field label="Mobile number" error={e.phone} hint={f.phone && phone !== f.phone ? `Will be saved as ${phone}` : "Each player needs their own number."}>
              {(p) => <input {...p} type="tel" inputMode="tel" autoComplete="off" value={f.phone} placeholder="98260 00000" onChange={(x) => set("phone")(x.target.value)} />}
            </Field>
            <Field label="Email" optional error={e.email}>{(p) => <input {...p} type="email" autoComplete="off" value={f.email} maxLength={255} onChange={(x) => set("email")(x.target.value)} />}</Field>
            <Field label="Aadhaar number" optional error={e.aadhaar} hint="Needed for full verification. Only the last 4 digits are shown afterwards, and it cannot be added later from this app.">
              {(p) => <input {...p} inputMode="numeric" autoComplete="off" value={f.aadhaar} maxLength={14} onChange={(x) => set("aadhaar")(x.target.value)} />}
            </Field>
          </>
        ) },
        { title: "Cricket profile", render: () => (
          <>
            <Choices compact legend="Batting (optional)" options={["RIGHT_HAND", "LEFT_HAND"]} value={f.batting} onChange={set("batting")} />
            <Field label="Bowling style" optional>{(p) => <input {...p} value={f.bowling} maxLength={40} list="bowling" onChange={(x) => set("bowling")(x.target.value)} />}</Field>
            <datalist id="bowling">{["Right arm fast", "Right arm medium", "Off break", "Leg break", "Left arm fast", "Left arm orthodox"].map((b) => <option key={b} value={b} />)}</datalist>
            <label className="check"><input type="checkbox" checked={f.keeper} onChange={(x) => setF((p) => ({ ...p, keeper: x.target.checked }))} /> Keeps wicket</label>
          </>
        ) },
        { title: "Review", render: (_, goTo) => (
          <Summary onEdit={goTo} rows={[
            ["Name", f.name, 0], ["Date of birth", f.dob && dateOnly(f.dob), 0], ["Gender", f.gender && label(f.gender), 0],
            ["Mobile", phone, 1], ["Email", f.email, 1], ["Aadhaar", aadhaar && `ending ${aadhaar.slice(-4)}`, 1],
            ["Batting", f.batting && label(f.batting), 2], ["Bowling", f.bowling, 2], ["Wicket-keeper", f.keeper ? "Yes" : "No", 2],
          ]} />
        ) },
      ]} />
    </>
  );
}
