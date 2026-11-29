import type { ApiEnvelope, TokenPair } from "./types";

const BASE = "/api/v1";
const KEY = "creaseos.tokens";

export class ApiError extends Error {
  constructor(public status: number, public code: string, message: string) {
    super(message);
  }
}

export function loadTokens(): TokenPair | null {
  try {
    const raw = localStorage.getItem(KEY);
    return raw ? (JSON.parse(raw) as TokenPair) : null;
  } catch {
    return null;
  }
}

export function saveTokens(t: TokenPair | null): void {
  try {
    if (t) localStorage.setItem(KEY, JSON.stringify(t));
    else localStorage.removeItem(KEY);
  } catch {
    /* storage unavailable: the session just won't survive a reload */
  }
}

let refreshing: Promise<boolean> | null = null;

async function refresh(): Promise<boolean> {
  const t = loadTokens();
  if (!t) return false;
  refreshing ??= (async () => {
    try {
      const res = await fetch(`${BASE}/auth/refresh`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ refreshToken: t.refreshToken }),
      });
      const body = (await res.json()) as ApiEnvelope<TokenPair>;
      if (res.ok && body.data) {
        saveTokens(body.data);
        return true;
      }
      saveTokens(null);
      return false;
    } catch {
      return false;
    } finally {
      refreshing = null;
    }
  })();
  return refreshing;
}

async function raw(path: string, init: RequestInit, auth: boolean): Promise<Response> {
  const headers = new Headers(init.headers);
  if (init.body && !headers.has("Content-Type")) headers.set("Content-Type", "application/json");
  const tokens = auth ? loadTokens() : null;
  if (tokens) headers.set("Authorization", `Bearer ${tokens.accessToken}`);
  let res = await fetch(BASE + path, { ...init, headers });
  if (res.status === 401 && tokens && (await refresh())) {
    const again = loadTokens();
    if (again) headers.set("Authorization", `Bearer ${again.accessToken}`);
    res = await fetch(BASE + path, { ...init, headers });
  }
  return res;
}

export async function api<T>(path: string, init: RequestInit = {}, auth = false): Promise<T> {
  const res = await raw(path, init, auth);
  let body: ApiEnvelope<T> | null = null;
  try {
    body = (await res.json()) as ApiEnvelope<T>;
  } catch {
    /* non-JSON error */
  }
  if (!res.ok || !body?.success) {
    throw new ApiError(res.status, body?.error?.code ?? "ERROR", body?.error?.message ?? `Request failed (${res.status})`);
  }
  return body.data as T;
}

export const publicGet = <T,>(path: string) => api<T>(path);
export const authGet = <T,>(path: string) => api<T>(path, {}, true);
export const authSend = <T,>(path: string, method: string, body?: unknown) =>
  api<T>(path, { method, body: body === undefined ? undefined : JSON.stringify(body) }, true);

/** Downloads a text file (CSV) with the bearer token. */
export async function download(path: string, filename: string): Promise<void> {
  const res = await raw(path, {}, true);
  if (!res.ok) throw new ApiError(res.status, "DOWNLOAD", `Download failed (${res.status})`);
  const url = URL.createObjectURL(await res.blob());
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}
