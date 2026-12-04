// Client-side copies of server rules, used only to guide choices. The API remains the authority.
import { authGet } from "./api";
import { useLoad } from "./hooks";
import type { OrgNode } from "./types";

export type Option = { value: string; title: string; hint?: string };

export const LEVELS: Option[] = [
  { value: "SCHOOL", title: "School", hint: "Within schools and colleges" },
  { value: "INTER_SCHOOL", title: "Inter-school", hint: "School against school" },
  { value: "CLUB", title: "Club", hint: "Clubs, academies, corporates" },
  { value: "INTER_CLUB", title: "Inter-club", hint: "Association club event" },
  { value: "DISTRICT", title: "District", hint: "Local institutions and districts" },
  { value: "DIVISIONAL", title: "Divisional", hint: "Local institutions and districts" },
  { value: "INTER_DIVISIONAL", title: "Inter-divisional", hint: "Division sides only" },
  { value: "STATE", title: "State", hint: "State, division and district sides" },
];

export const FORMATS: Option[] = [
  { value: "T10", title: "T10", hint: "10 overs a side" },
  { value: "T20", title: "T20", hint: "20 overs a side" },
  { value: "ONE_DAY", title: "One day", hint: "50 overs unless changed" },
  { value: "CUSTOM_OVERS", title: "Custom overs", hint: "You choose the length" },
  { value: "MULTI_DAY_2", title: "2 day", hint: "Unlimited overs" },
  { value: "MULTI_DAY_3", title: "3 day", hint: "Unlimited overs" },
  { value: "MULTI_DAY_4", title: "4 day", hint: "Unlimited overs" },
];

export const AGES = ["U12", "U14", "U16", "U19", "U23", "SENIOR", "OPEN", "WOMEN_U19", "WOMEN_SENIOR"];
export const BALLS = ["LEATHER", "TENNIS", "SOFT_BALL"];
export const DOC_TYPES = ["SCHOOL_ID_CARD", "SCHOOL_BONAFIDE", "BIRTH_CERT", "AADHAAR", "TW3_BONE_TEST", "TRANSFER_NOC"];

export const KYC_POLICIES: Option[] = [
  { value: "NONE", title: "No checks", hint: "Anyone on the season roster can play" },
  { value: "BASIC_SCHOOL_ID", title: "School ID", hint: "Players need basic verification" },
  { value: "STRICT_ASSOCIATION_KYC", title: "Association KYC", hint: "Players need full verification" },
];

export const strictKycRequired = (level: string) => !["SCHOOL", "INTER_SCHOOL", "CLUB"].includes(level);

const SCHOOLS = ["SCHOOL", "COLLEGE"];
const CLUBS = ["CLUB", "ACADEMY", "CORPORATE"];

export function teamAllowed(level: string, orgType: string): boolean {
  switch (level) {
    case "SCHOOL": case "INTER_SCHOOL": return SCHOOLS.includes(orgType);
    case "CLUB": case "INTER_CLUB": return CLUBS.includes(orgType);
    case "DISTRICT": case "DIVISIONAL": return [...SCHOOLS, ...CLUBS, "DISTRICT"].includes(orgType);
    case "INTER_DIVISIONAL": return orgType === "DIVISION";
    default: return ["STATE", "DIVISION", "DISTRICT"].includes(orgType);
  }
}

export function tierFor(orgType: string): string {
  if (SCHOOLS.includes(orgType)) return "SCHOOL";
  if (CLUBS.includes(orgType)) return "CLUB";
  return orgType === "STATE" ? "STATE_REP" : "DIVISION_REP";
}

export function ageEligible(group: string, dob: string, gender: string, cutoff: string): boolean {
  if (group.startsWith("WOMEN") && gender !== "FEMALE") return false;
  const under = /U(\d+)$/.exec(group);
  if (!under || group === "WOMEN_SENIOR") return true;
  const [by, bm, bd] = dob.split("-").map(Number);
  const [cy, cm, cd] = cutoff.split("-").map(Number);
  const years = cy - by - (cm < bm || (cm === bm && cd < bd) ? 1 : 0);
  return years < Number(under[1]);
}

export function kycSatisfies(policy: string, status: string): boolean {
  if (policy === "NONE") return true;
  if (policy === "BASIC_SCHOOL_ID") return status === "BASIC_VERIFIED" || status === "VERIFIED";
  return status === "VERIFIED";
}

export const NEXT_STATUS: Record<string, { to: string; action: string; confirm?: string }[]> = {
  DRAFT: [
    { to: "REGISTRATION_OPEN", action: "Open registration" },
    { to: "ONGOING", action: "Start tournament", confirm: "Start the tournament? Squads lock and no more teams can be added." },
  ],
  REGISTRATION_OPEN: [{ to: "ONGOING", action: "Start tournament", confirm: "Start the tournament? Squads lock and no more teams can be added." }],
  ONGOING: [{ to: "COMPLETED", action: "Mark completed", confirm: "Mark the tournament completed? This cannot be reversed." }],
  COMPLETED: [{ to: "ARCHIVED", action: "Archive", confirm: "Archive the tournament? This cannot be reversed." }],
  ARCHIVED: [],
};

export function useOrgs() {
  return useLoad(async () => {
    const flat: OrgNode[] = [];
    const walk = (n: OrgNode) => { flat.push(n); n.children.forEach(walk); };
    (await authGet<OrgNode[]>("/orgs/tree")).forEach(walk);
    return flat;
  }, []);
}
