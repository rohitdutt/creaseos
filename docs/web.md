# Web portal

React 18 + TypeScript + Vite in `web/`. It talks to the API on the same origin (`/api/v1`): Caddy routes `/api/*` to the backend and everything else to the web container, and in development Vite proxies `/api` to `localhost:8080`, so there is no CORS setup.

## Run

```
cd web && npm install
npm run dev        # http://localhost:5173, backend on :8080
npm run build      # tsc type-check, then the production bundle in dist/
docker compose --profile web up --build
```

## What is in it

Public, no sign-in:
- Tournament list, then per tournament: fixtures, standings (grouped, with NRR) and notices with a calendar (.ics) link.
- Match page: scorecard over plain HTTP first, then the SSE stream (`/public/matches/{id}/stream`). If the stream drops it polls every 5 seconds until it reconnects.

Admin, after sign-in (phone or email plus password):
- Organisation tree limited to what the account may see, and its roles.
- Per organisation: roster approvals and the ledger trial balance with a CSV export. A debit/credit mismatch is shown as an error.

Tokens are kept in `localStorage`; a 401 triggers one refresh and retry. Anything the API refuses (a role the account does not hold) is shown as the API's message, the real authorisation is on the server.

## Scorer screen (`/admin/tournaments/:id/matches/:matchId/score`)
- Toss, then striker, non-striker and bowler pickers (squads come from the tournament squad endpoint), run keys 0 to 6, wide, no ball, bye, leg bye, wicket with how out and who is out, undo, end innings, end match.
- Offline-first: every action gets its `clientEventUuid`, is saved to `localStorage` for that match first, and is sent in order when the connection allows (every 8 s, on the browser's `online` event, or "Send now"). A resend after a lost response is safe because the server skips events it already has.
- A batch the server rejects (422) stops the queue and shows the reason; "Discard the rejected ball" removes that one event and carries on.
- Strike rotates on odd runs and at the end of an over; "Swap ends" fixes anything else. After a wicket the scorer picks the new batter.
- Limits: the queue lives in one browser, so a cleared browser loses unsent balls and two devices scoring one match are not coordinated. Follow-on in multi-day matches is not modelled (the batting side simply alternates). Penalty runs have no button yet.

## Onboarding flows
- **Player** (organisation page, Players tab): a wizard (who, contact and ID, cricket profile, review) registers the player, then their page walks through documents, verification and the season roster. Steps can be revisited at any time.
- **Tournament** (Tournaments tab, drafts included): a wizard (basics, format, dates and eligibility, review) creates a draft. Its page has a setup checklist, status actions limited to the allowed transitions, teams with squad progress, and match scheduling.
- **Team**: a wizard that only offers organisations allowed at the competition level, then opens the squad screen. Players are picked by name, with a hint when the server is likely to refuse one; adding by player code still works.
- A season can be created inline when an organisation has none of its own or above it (administrators only).

Organiser reads behind these screens: `GET /players?orgId=&q=`, `GET /tournaments?orgId=`, `GET /tournaments/{id}`, `GET /tournaments/{id}/teams`, `GET /tournaments/{id}/fixtures`, `GET /orgs/{orgId}/seasons?includeParents=true`. Squad and roster rows now carry player name and code.

## Not built yet
Honorarium and refund screens, venues, editing a player or team after creation, officials pickers by name (matches take ids today), penalty runs in the scorer.

Document upload sends the file straight to object storage through a presigned URL. With the local compose file that URL points at `http://storage:9000`, which a browser cannot reach, so uploads need an externally reachable storage endpoint (with CORS allowed for the web origin).
