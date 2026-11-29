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

## Not built yet

Scorer entry screen with offline queue, tournament and squad creation forms, notice editor, honorarium and refund screens, player registration with document upload. The API for all of them exists.
