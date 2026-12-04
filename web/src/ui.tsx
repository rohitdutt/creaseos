import { useEffect, useId, useRef, useState, type FormEvent, type ReactNode } from "react";
import { Link } from "react-router-dom";
import { label } from "./format";
import type { Option } from "./domain";

const PATHS = {
  check: "M5 12.5l4.5 4.5L19 7.5",
  plus: "M12 5v14M5 12h14",
  arrow: "M5 12h14M13 6l6 6-6 6",
  back: "M19 12H5M11 6l-6 6 6 6",
  trophy: "M8 4h8v5a4 4 0 01-8 0V4zM8 6H4v1a4 4 0 004 4M16 6h4v1a4 4 0 01-4 4M12 13v4M8 20h8M9.5 17h5",
  users: "M9 11a4 4 0 100-8 4 4 0 000 8zM2 21a7 7 0 0114 0M16 3.5a4 4 0 010 7.5M18 14.5a7 7 0 014 6.5",
  calendar: "M4 6h16v14H4zM4 10h16M8 3v5M16 3v5",
};

export function Icon({ name }: { name: keyof typeof PATHS }) {
  return (
    <svg className="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d={PATHS[name]} />
    </svg>
  );
}

export function PageHeader({ back, title, meta, actions }: { back?: { to: string; label: string }; title: string; meta?: ReactNode; actions?: ReactNode }) {
  return (
    <div className="page-header">
      {back && <Link className="backlink" to={back.to}><Icon name="back" />{back.label}</Link>}
      <div className="page-title">
        <div><h1>{title}</h1>{meta && <div className="meta">{meta}</div>}</div>
        {actions && <div className="actions">{actions}</div>}
      </div>
    </div>
  );
}

const TONES: Record<string, string> = {
  VERIFIED: "good", APPROVED: "good", BASIC_VERIFIED: "good", ONGOING: "good", REGISTRATION_OPEN: "good",
  PENDING: "warn", SUBMITTED: "warn", UNDER_REVIEW: "warn", DRAFT: "warn",
  REJECTED: "bad",
};

export function Status({ value }: { value: string }) {
  return <span className={`badge ${TONES[value] ?? ""}`}>{label(value)}</span>;
}

export function Empty({ title, children }: { title: string; children?: ReactNode }) {
  return <div className="empty"><strong>{title}</strong>{children}</div>;
}

export function ErrorText({ message }: { message: string | null }) {
  return message ? <p className="alert" role="alert">{message}</p> : null;
}

/** Runs one server action at a time and keeps the API's message when it refuses. */
export function useAction() {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  async function run(fn: () => Promise<unknown>): Promise<boolean> {
    setBusy(true);
    setError(null);
    try {
      await fn();
      return true;
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
      return false;
    } finally {
      setBusy(false);
    }
  }
  return { busy, error, run };
}

type ControlProps = { id: string; "aria-invalid"?: true; "aria-describedby"?: string };

export function Field({ label: text, hint, error, optional, children }: { label: string; hint?: ReactNode; error?: string; optional?: boolean; children: (p: ControlProps) => ReactNode }) {
  const id = useId();
  const note = error ?? hint;
  return (
    <div className="field">
      <label htmlFor={id}>{text}{optional && <span className="muted"> (optional)</span>}</label>
      {children({ id, "aria-invalid": error ? true : undefined, "aria-describedby": note ? `${id}-note` : undefined })}
      {note && <small id={`${id}-note`} className={error ? "error" : "muted"}>{note}</small>}
    </div>
  );
}

export function Choices({ legend, value, onChange, options, error, compact, disabled }: { legend: string; value: string; onChange: (v: string) => void; options: (Option | string)[]; error?: string; compact?: boolean; disabled?: (v: string) => boolean }) {
  const name = useId();
  return (
    <fieldset className="choices-set">
      <legend>{legend}</legend>
      <div className={compact ? "choices compact" : "choices"}>
        {options.map((raw) => {
          const o = typeof raw === "string" ? { value: raw, title: label(raw) } : raw;
          return (
            <label key={o.value} className="choice">
              <input type="radio" name={name} value={o.value} checked={value === o.value} disabled={disabled?.(o.value)} aria-invalid={error ? true : undefined} onChange={() => onChange(o.value)} />
              <span><strong>{o.title}</strong>{o.hint && <small>{o.hint}</small>}</span>
            </label>
          );
        })}
      </div>
      {error && <small className="error" role="alert">{error}</small>}
    </fieldset>
  );
}

export function Stepper({ titles, current, onSelect, done }: { titles: string[]; current: number; onSelect: (i: number) => void; done?: (i: number) => boolean }) {
  return (
    <nav aria-label="Progress">
      <p className="step-count">Step {current + 1} of {titles.length}: <strong>{titles[current]}</strong></p>
      <ol className="stepper">
        {titles.map((t, i) => {
          const complete = done ? done(i) : i < current;
          return (
            <li key={t} className={i === current ? "current" : complete ? "done" : ""}>
              <button type="button" onClick={() => onSelect(i)} disabled={!done && i > current} aria-current={i === current ? "step" : undefined}>
                <span className="dot">{complete && i !== current ? <Icon name="check" /> : i + 1}</span>
                <span className="step-title">{t}</span>
              </button>
            </li>
          );
        })}
      </ol>
    </nav>
  );
}

export type Errors = Record<string, string>;
export interface Step {
  title: string;
  validate?: () => Errors;
  render: (errors: Errors, goTo: (i: number) => void) => ReactNode;
}

export function Wizard({ steps, finishLabel, onFinish, cancelTo }: { steps: Step[]; finishLabel: string; onFinish: () => Promise<unknown>; cancelTo: string }) {
  const [index, setIndex] = useState(0);
  const [errors, setErrors] = useState<Errors>({});
  const action = useAction();
  const form = useRef<HTMLFormElement>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const moved = useRef(false);
  const last = index === steps.length - 1;

  const goTo = (i: number) => { moved.current = true; setErrors({}); setIndex(i); };
  useEffect(() => { if (moved.current) heading.current?.focus(); }, [index]);
  useEffect(() => { form.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus(); }, [errors]);

  async function submit(e: FormEvent) {
    e.preventDefault();
    // Check every step up to this one, so a value that became invalid after going back is caught.
    for (let i = 0; i <= index; i++) {
      const found = steps[i].validate?.() ?? {};
      if (Object.keys(found).length) {
        moved.current = true;
        setIndex(i);
        setErrors(found);
        return;
      }
    }
    if (last) await action.run(onFinish);
    else goTo(index + 1);
  }

  return (
    <div className="wizard">
      <Stepper titles={steps.map((s) => s.title)} current={index} onSelect={goTo} />
      <form ref={form} className="panel" onSubmit={submit} noValidate>
        <h2 ref={heading} tabIndex={-1}>{steps[index].title}</h2>
        {steps[index].render(errors, goTo)}
        <ErrorText message={action.error} />
        <div className="wizard-actions">
          {index === 0
            ? <Link className="button secondary" to={cancelTo}>Cancel</Link>
            : <button type="button" className="secondary" onClick={() => goTo(index - 1)}>Back</button>}
          <button disabled={action.busy}>{action.busy ? "Saving…" : last ? finishLabel : "Continue"}</button>
        </div>
      </form>
    </div>
  );
}

export function Summary({ rows, onEdit }: { rows: [string, ReactNode, number][]; onEdit: (step: number) => void }) {
  return (
    <dl className="summary">
      {rows.map(([name, value, step]) => (
        <div key={name}>
          <dt>{name}</dt>
          <dd>{value || <span className="muted">Not given</span>}</dd>
          <dd><button type="button" className="link" onClick={() => onEdit(step)} aria-label={`Edit ${name.toLowerCase()}`}>Edit</button></dd>
        </div>
      ))}
    </dl>
  );
}
