import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import { useAuth } from "./auth";

export function State({ loading, error, children }: { loading: boolean; error: string | null; children: ReactNode }) {
  if (loading) return <p className="muted">Loading…</p>;
  if (error) return <p className="error" role="alert">{error}</p>;
  return <>{children}</>;
}

export function Badge({ text, tone }: { text: string; tone?: "live" | "done" | "plain" }) {
  return <span className={`badge ${tone ?? "plain"}`}>{text}</span>;
}

const EXTRA = /^(Wd|Nb|Lb|B)/i;

/** One delivery as a round chip. The text carries the meaning; colour only helps the eye. */
export function Ball({ text }: { text: string }) {
  const kind = /W(?!d)/.test(text) ? "wicket" : EXTRA.test(text) ? "extra" : text === "4" ? "four" : text === "6" ? "six" : "";
  return <li className={`ball ${kind}`}>{text}</li>;
}

/** Way from a public page into the organiser screens, shown to administrators. The server still checks each request. */
export function AdminLink({ to, text }: { to: string; text: string }) {
  const { me } = useAuth();
  if (!me?.memberships.some((m) => m.role === "SUPER_ADMIN" || m.role === "ORG_ADMIN")) return null;
  return <p><Link className="button" to={to}>{text}</Link></p>;
}
