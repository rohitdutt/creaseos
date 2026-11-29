import type { ReactNode } from "react";

export function State({ loading, error, children }: { loading: boolean; error: string | null; children: ReactNode }) {
  if (loading) return <p className="muted">Loading…</p>;
  if (error) return <p className="error" role="alert">{error}</p>;
  return <>{children}</>;
}

export function Badge({ text, tone }: { text: string; tone?: "live" | "done" | "plain" }) {
  return <span className={`badge ${tone ?? "plain"}`}>{text}</span>;
}
