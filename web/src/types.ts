export interface ApiEnvelope<T> {
  success: boolean;
  data?: T;
  error?: { code: string; message: string };
}

export interface TokenPair {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresInSeconds: number;
}

export interface Membership {
  orgId: string;
  orgCode: string;
  role: string;
}

export interface Me {
  user: { id: string; phone: string; email: string | null; fullName: string };
  memberships: Membership[];
}

export interface Tournament {
  id: string;
  hostOrgId: string;
  seasonId: string;
  name: string;
  competitionLevel: string;
  ageGroup: string;
  format: string;
  ballType: string | null;
  oversPerInnings: number | null;
  kycPolicy: string;
  squadRules: { players_per_side: number; max_squad_size: number };
  startDate: string | null;
  endDate: string | null;
  status: string;
}

export interface Fixture {
  id: string;
  homeTeamId: string;
  homeTeam: string;
  awayTeamId: string;
  awayTeam: string;
  groupName: string | null;
  venue: string | null;
  scheduledStart: string;
  status: string;
  resultSummary: string | null;
  winnerTeamId: string | null;
}

export interface StandingRow {
  rank: number;
  teamId: string;
  team: string;
  group: string | null;
  played: number;
  won: number;
  lost: number;
  tied: number;
  drawn: number;
  noResult: number;
  points: number | string;
  netRunRate: number | string | null;
  quotient: number | string | null;
}

export interface Notice {
  id: string;
  orgId: string;
  title: string;
  body: string;
  category: string;
  targetAgeGroup: string | null;
  eventStart: string | null;
  eventEnd: string | null;
  publishedAt: string;
  version: number;
}

export interface Batter {
  playerId: string;
  name: string;
  runs: number;
  balls: number;
  fours: number;
  sixes: number;
  out: boolean;
  howOut: string | null;
}

export interface Bowler {
  playerId: string;
  name: string;
  overs: string;
  runs: number;
  wickets: number;
  economy: number;
}

export interface Innings {
  inningsNo: number;
  battingTeam: string;
  runs: number;
  wickets: number;
  overs: string;
  runRate: number;
  extras: { total: number; wides: number; noBalls: number; byes: number; legByes: number; penalty: number };
  batting: Batter[];
  bowling: Bowler[];
  fallOfWickets: { wicketNo: number; runs: number; name: string; overs: string }[];
  closed: boolean;
  allOut: boolean;
  chase: { target: number; runsNeeded: number; ballsRemaining: number; requiredRate: number | null } | null;
}

export interface Scorecard {
  matchId: string;
  status: string;
  format: string;
  oversPerInnings: number | null;
  matchEnded: boolean;
  innings: Innings[];
  live: { inningsNo: number; recentBalls: string[] } | null;
  warnings: string[];
}

export interface OrgNode {
  id: string;
  code: string;
  name: string;
  orgType: string;
  city: string | null;
  status: string;
  children: OrgNode[];
}

export interface Roster {
  id: string;
  playerId: string;
  memberOrgId: string;
  affiliationTier: string;
  seasonLabel: string;
  ageGroup: string;
  status: string;
  seasonId: string;
  playerName: string | null;
  playerCode: string | null;
}

export interface Balances {
  accounts: { account: string; type: string; debitPaise: number; creditPaise: number }[];
  totalDebitPaise: number;
  totalCreditPaise: number;
}

export interface Season {
  id: string;
  orgId: string;
  name: string;
  startDate: string;
  endDate: string;
  ageCutoffDate: string;
  active: boolean | null;
}

export interface Team {
  id: string;
  tournamentId: string;
  representingOrgId: string;
  teamName: string;
  groupName: string | null;
}

export interface SquadPlayer {
  playerId: string;
  captain: boolean;
  wicketKeeper: boolean;
  playerName: string | null;
  playerCode: string | null;
  kycStatus: string | null;
}

export interface TeamSummary extends Team {
  representingOrgName: string;
  squadSize: number;
}

export interface PlayerListItem {
  id: string;
  playerCode: string;
  fullName: string;
  dateOfBirth: string;
  gender: string;
  wicketKeeper: boolean;
  kycStatus: string;
}

export interface Player extends PlayerListItem {
  phone: string;
  battingStyle: string | null;
  bowlingStyle: string | null;
  aadhaarLast4: string | null;
  kycRejectionReason: string | null;
  orgIds: string[];
}

export interface PlayerDocument {
  id: string;
  docType: string;
  mimeType: string;
  fileSizeBytes: number;
  verified: boolean;
  uploadedAt: string;
}

export interface PlayerSummary {
  id: string;
  fullName: string;
  playerCode: string;
}
