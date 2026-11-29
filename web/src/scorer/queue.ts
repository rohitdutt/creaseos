import { ApiError, authSend } from "../api";

export type ExtraType = "WIDE" | "NO_BALL" | "BYE" | "LEG_BYE";
export type EventType = "DELIVERY" | "UNDO" | "INNINGS_END" | "MATCH_END";

/** The wire shape of one scorer action; matches the API's EventInput. */
export interface BallPayload {
  clientEventUuid: string;
  eventType: EventType;
  targetEventUuid?: string;
  inningsNo: number;
  overNo: number;
  ballNo: number;
  battingTeamId?: string;
  strikerId?: string;
  nonStrikerId?: string;
  bowlerId?: string;
  runsOffBat?: number;
  extraType?: ExtraType;
  extraRuns?: number;
  wicket?: boolean;
  wicketType?: string;
  dismissedPlayerId?: string;
  recordedAtClient: string;
}

/** What the scorer sees in the "this over" list; kept beside the queue so undo can find its target. */
export interface LogEntry {
  uuid: string;
  inningsNo: number;
  kind: "DELIVERY" | "INNINGS_END" | "MATCH_END";
  text: string;
  legal: boolean;
  runs: number;
  wicket: boolean;
  undone: boolean;
}

export interface ScorerState {
  pending: BallPayload[];
  log: LogEntry[];
}

const key = (matchId: string) => `creaseos.scorer.${matchId}`;

export function loadState(matchId: string): ScorerState {
  try {
    const raw = localStorage.getItem(key(matchId));
    if (raw) return JSON.parse(raw) as ScorerState;
  } catch {
    /* fall through to an empty state */
  }
  return { pending: [], log: [] };
}

export function saveState(matchId: string, s: ScorerState): void {
  try {
    localStorage.setItem(key(matchId), JSON.stringify(s));
  } catch {
    /* storage full or blocked: the queue still works until the page is closed */
  }
}

export type FlushResult =
  | { kind: "ok"; sent: number }
  | { kind: "offline" }
  | { kind: "rejected"; message: string; index: number | null };

/**
 * Sends up to 500 queued events in order. A retry after a lost response is safe because the server skips events
 * it already stored (same clientEventUuid). A 4xx means the batch itself is wrong and will not fix itself.
 */
export async function flush(matchId: string, pending: BallPayload[]): Promise<FlushResult> {
  if (pending.length === 0) return { kind: "ok", sent: 0 };
  const batch = pending.slice(0, 500);
  try {
    await authSend(`/matches/${matchId}/events`, "POST", { events: batch });
    return { kind: "ok", sent: batch.length };
  } catch (e) {
    if (e instanceof ApiError && e.status >= 400 && e.status < 500 && e.status !== 408 && e.status !== 429) {
      const m = /events\[(\d+)\]/.exec(e.message);
      return { kind: "rejected", message: e.message, index: m ? Number(m[1]) : null };
    }
    return { kind: "offline" };
  }
}

export const newId = (): string => crypto.randomUUID();
