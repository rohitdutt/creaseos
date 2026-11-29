export const dateTime = (iso: string | null): string =>
  iso ? new Date(iso).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" }) : "";

export const dateOnly = (iso: string | null): string =>
  iso ? new Date(iso).toLocaleDateString(undefined, { dateStyle: "medium" }) : "";

export const num = (v: number | string | null | undefined, digits = 3): string => {
  if (v === null || v === undefined) return "-";
  const n = typeof v === "number" ? v : Number(v);
  return Number.isFinite(n) ? n.toFixed(digits) : String(v);
};

export const rupees = (paise: number): string =>
  (paise / 100).toLocaleString("en-IN", { style: "currency", currency: "INR" });

export const label = (s: string): string => s.replace(/_/g, " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase());
