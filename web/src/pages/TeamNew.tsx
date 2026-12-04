import { useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { authGet, authSend } from "../api";
import { State } from "../components";
import { teamAllowed, useOrgs } from "../domain";
import { label } from "../format";
import { useLoad } from "../hooks";
import type { Team, TeamSummary, Tournament } from "../types";
import { Choices, Empty, Field, PageHeader, Summary, Wizard, type Errors } from "../ui";

export default function TeamNew() {
  const { id = "" } = useParams();
  const nav = useNavigate();
  const t = useLoad(() => authGet<Tournament>(`/tournaments/${id}`), [id]);
  const existing = useLoad(() => authGet<TeamSummary[]>(`/tournaments/${id}/teams`), [id]);
  const orgs = useOrgs();
  const [org, setOrg] = useState("");
  const [name, setName] = useState("");
  const [group, setGroup] = useState("");
  const [search, setSearch] = useState("");
  const back = `/admin/tournaments/${id}`;

  const eligible = (orgs.data ?? []).filter((o) => t.data && teamAllowed(t.data.competitionLevel, o.orgType));
  const shown = eligible.filter((o) => o.id === org || `${o.name} ${o.city ?? ""}`.toLowerCase().includes(search.trim().toLowerCase()));
  const chosen = eligible.find((o) => o.id === org);
  const groups = [...new Set((existing.data ?? []).map((x) => x.groupName).filter(Boolean))] as string[];

  function choose(v: string) {
    // Keep a typed name; replace one that was only the previous suggestion.
    if (!name || name === chosen?.name) setName(eligible.find((o) => o.id === v)?.name ?? "");
    setOrg(v);
  }
  const details = (): Errors => {
    if (!name.trim()) return { name: "Give the team a name." };
    if ((existing.data ?? []).some((x) => x.representingOrgId === org && x.teamName.toLowerCase() === name.trim().toLowerCase())) return { name: "This organisation already has a team with that name." };
    return {};
  };

  return (
    <>
      <PageHeader back={{ to: back, label: t.data?.name ?? "Tournament" }} title="Add a team" />
      <State loading={t.loading || orgs.loading} error={t.error ?? orgs.error}>
        {t.data && eligible.length === 0 ? (
          <Empty title="No organisation can enter this tournament"><span>{label(t.data.competitionLevel)} competitions only accept certain organisation types, and you have none of them.</span></Empty>
        ) : (
          <Wizard cancelTo={back} finishLabel="Add team and pick squad" onFinish={async () => {
            const team = await authSend<Team>(`/tournaments/${id}/teams`, "POST", { representingOrgId: org, teamName: name.trim(), groupName: group.trim() || undefined });
            nav(`/admin/tournaments/${id}/teams/${team.id}`, { replace: true });
          }} steps={[
            { title: "Organisation", validate: (): Errors => (org ? {} : { org: "Choose who this team represents." }), render: (e) => (
              <>
                {eligible.length > 6 && <Field label="Search organisations">{(p) => <input {...p} type="search" value={search} onChange={(x) => setSearch(x.target.value)} />}</Field>}
                <Choices legend="Who does this team represent?" value={org} onChange={choose} error={e.org}
                  options={shown.map((o) => ({ value: o.id, title: o.name, hint: [label(o.orgType), o.city].filter(Boolean).join(" · ") }))} />
                {shown.length === 0 && <p className="muted">Nothing matches that search.</p>}
                {t.data && <p className="muted">Only organisations allowed in {label(t.data.competitionLevel).toLowerCase()} competitions are listed.</p>}
              </>
            ) },
            { title: "Team details", validate: details, render: (e) => (
              <>
                <Field label="Team name" error={e.name}>{(p) => <input {...p} value={name} maxLength={150} onChange={(x) => setName(x.target.value)} />}</Field>
                <Field label="Group" optional hint="Used to group standings, for example A or B.">
                  {(p) => <><input {...p} className="short" list="groups" value={group} maxLength={32} onChange={(x) => setGroup(x.target.value)} /><datalist id="groups">{groups.map((g) => <option key={g} value={g} />)}</datalist></>}
                </Field>
              </>
            ) },
            { title: "Review", render: (_, goTo) => <Summary onEdit={goTo} rows={[["Organisation", chosen?.name, 0], ["Team name", name, 1], ["Group", group, 1]]} /> },
          ]} />
        )}
      </State>
    </>
  );
}
