# creaseos

Multi-tenant cricket association platform (schools and clubs, IDCA, MPCA).

Layout: `backend/` (Spring Boot 4.2, Java 25, MySQL, Flyway), `web/` (React portal, see docs/web.md), `infra/` (Caddy, backup script), `docker-compose.yml`, `docs/`.

Quick start with Docker and demo logins: `docs/operations.md`. Module notes: `docs/scoring.md`, `docs/standings.md`, `docs/finance.md`, `docs/notices-outbox.md`.

## Backend: local run and tests
Needs Java 25 and Docker. MySQL and Redis run from `docker-compose.yml`, so there is nothing to install locally:

```bash
cp .env.example .env                 # fill the empty secrets: openssl rand -hex 32
docker compose up -d mysql redis     # check with docker compose ps: mysql should become healthy
set -a; . ./.env; set +a             # Spring does not read .env; export it into your shell (or your IDE run configuration)
cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=dev
```
The database is published on `127.0.0.1:3306` (`MYSQL_PORT`), so the `application.yml` defaults work from the host. Override with `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`; `mvn test` uses the same compose MySQL. Data lives in the `mysql-data` volume; `docker compose down -v` wipes it.
Flyway applies `backend/src/main/resources/db/migration` at startup. Tests use the configured MySQL (CI uses a MySQL 8.4 service container).

## Running the API
Set `JWT_SECRET` (at least 32 bytes) before `mvn spring-boot:run`; tests use a fixed test secret via the `test` profile.
Phase 1 endpoints: `/api/v1/auth/{register,login,refresh,me}`, `/api/v1/orgs` (create, `/tree`, `/{id}/reparent`, `/{id}/memberships`).
Org hierarchy on MySQL: `organizations.parent_org_id` is the source of truth, `org_closure` (ancestor, descendant, depth) drives access checks, `org_path` is display only.

## Phase 2 configuration
`AADHAAR_PEPPER` (32+ bytes): server-side key for the Aadhaar duplicate-check hash; without it, registering a player with an Aadhaar answers 503.
Document storage (Cloudflare R2, or the RustFS container in `docker-compose.yml` locally) is configured with `APP_STORAGE_BUCKET`, `APP_STORAGE_ENDPOINT`, `APP_STORAGE_REGION`, `APP_STORAGE_ACCESS_KEY`, `APP_STORAGE_SECRET_KEY`. Unset, document endpoints answer 503.
