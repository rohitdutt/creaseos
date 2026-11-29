# Notices, calendar and the outbox

## Notices
- `POST /notices` (administrator of the org, or its club manager / school coordinator), `PUT /notices/{id}` (version checked, 409 `STALE_VERSION` if someone else edited first; each edit bumps `version`, which is the ICS `SEQUENCE`).
- Categories CIRCULAR, TRIAL, FIXTURE_ALERT, AGM, NEWS; optional target age group (empty = everyone); optional event window (`eventEnd` needs `eventStart`).
- `GET /public/notices?orgId=` returns what applies to that organization: its own notices and those of every ancestor, so an MPCA circular reaches an IDCA club. `includeDescendants=true` instead rolls up its own and everything below. Filters: `category`, `ageGroup` (notices with no target also match), `eventsOnly`, `limit` (max 500).
- `GET /public/notices/calendar.ics` is an RFC 5545 calendar of the notices that have an event window (same filters). Lines end CRLF, are folded at 75 octets, text is escaped, and control characters are stripped so a notice cannot add calendar properties.
- `attachment_key` exists in the table but there is no upload endpoint yet.

## Outbox
`NOTICE_PUBLISHED`, `NOTICE_UPDATED` and `SCORECARD_UPDATED` rows are written in the same transaction as the change. `OutboxScheduler` drains them every `app.outbox.poll-ms` (5 s) with `FOR UPDATE SKIP LOCKED`, so several nodes can run it. Delivery is at least once: handlers must be idempotent. A failure backs off 30 s, 60 s, 2 min ... up to 1 h; after `app.outbox.max-attempts` (8) the event becomes `FAILED_DLQ`. SUPER_ADMIN can list dead letters (`GET /admin/outbox`) and put one back (`POST /admin/outbox/{id}/retry`). Processed rows are purged after 14 days.

The notice handler calls a `NotificationSender`; the default implementation only logs. Email, push or WhatsApp delivery plugs in by replacing that bean.
