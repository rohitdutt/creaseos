# Operations

## Run it locally
```bash
cp .env.example .env            # then fill the empty secrets: openssl rand -hex 32
# for demo data add to .env:  SPRING_PROFILES_ACTIVE=dev   (and optionally DEMO_PASSWORD=<something you choose>)
docker compose up --build
```
The API answers at `https://localhost/api/v1/...` (Caddy's local certificate; use `-k` with curl) and `/actuator/health/readiness`. Object-store console (RustFS): `http://127.0.0.1:9001`, signed in with `MINIO_ROOT_USER` and `MINIO_ROOT_PASSWORD`.

Backend on the host (IDE or mvn) with only the databases in Docker: `docker compose up -d mysql redis`, export `.env` (`set -a; . ./.env; set +a`), then `cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=dev`. MySQL is published on `127.0.0.1:${MYSQL_PORT:-3306}`, Redis on `127.0.0.1:${REDIS_PORT:-6379}`. Flyway migrates on first start. Moving from a MySQL installed on the Mac: stop it (or change `MYSQL_PORT`), dump with `mysqldump --single-transaction creaseos > creaseos.sql`, and load it with `docker compose exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" creaseos' < creaseos.sql`.

## First platform admin (production)
Set `BOOTSTRAP_ADMIN_PHONE` and `BOOTSTRAP_ADMIN_PASSWORD`, start the backend once, log in, then delete the password variable. The backend creates the root organization (`mpca` by default), the user, a SUPER_ADMIN membership and a platform administrator entry. It does nothing for a phone that has ever been a SUPER_ADMIN, so it never resets that password or restores revoked rights. Everything else (organizations, admins) is then created through the API.

## Platform administrators
Platform-wide powers (creating a top-level organization, making a subtree top-level, the outbox dead-letter endpoints) come only from the `platform_admins` table. Holding `SUPER_ADMIN` in an organization does not grant them, and revoking that membership does not remove them. There is no API to manage the table.

The upgrade that added the table copied in everyone who then held an active `SUPER_ADMIN` membership (an existing dev database gets the demo MPCA admin this way). Every start logs `Platform administrators (n): ...`. After upgrading, read that line and remove anyone who should not be there:
```sql
DELETE p FROM platform_admins p JOIN users u ON u.id = p.user_id WHERE u.phone = '+91...';
```
A removed administrator is not restored by a restart: setup skips any phone that has ever held `SUPER_ADMIN`, even a revoked one. Still unset the bootstrap variables once the first admin exists.

## Demo data (profile `dev` only)
Creates MPCA > IDCA > 2 clubs and 2 schools in Indore, the 2026-27 season, the two sample tournaments and one login per role. The password is `DEMO_PASSWORD` if set, otherwise a random one printed once in the backend log. Never run `dev` in production.

| Phone | Role |
|---|---|
| +919000000001 | MPCA super admin |
| +919000000002 | IDCA admin |
| +919000000003 | Club manager (Indore Cricket Club) |
| +919000000004 | School coordinator (Demo Public School Indore) |
| +919000000005 | Scorer |
| +919000000006 | Player (Demo Player) |

### Sample tournament data
The same profile then adds enough to start a tournament (`SampleTournamentSeeder`): 8 clubs and 8 schools under IDCA, each with 14 verified, rostered players (seniors for clubs, under-12s for schools), 2 grounds, and "IDCA Winter T20 Cup (sample)", open for registration with the 8 club squads filled. Sign in as +919000000002 (IDCA admin). The sample players have no password.

It runs on backend start and is skipped once the sample tournament exists:
```bash
docker compose up -d --build backend     # with SPRING_PROFILES_ACTIVE=dev in .env
```

## Behind Caddy
Caddy terminates HTTPS and proxies `/api/*` to the backend. The backend trusts `X-Forwarded-For` only from private-range proxies, so the per-address rate limits see real clients. Live-score streams (`/api/v1/public/matches/{id}/stream`) are proxied unbuffered. Prometheus metrics (`/actuator/prometheus`) are not exposed through Caddy; scrape the backend on the internal network.

## Backups
`infra/scripts/backup-mysql-to-r2.sh` dumps MySQL (single transaction, so consistent), compresses it and uploads to R2 or S3. Run it from cron; use a write-only key for the bucket and a lifecycle rule to expire old backups. Restore into an empty database with `gunzip -c file.sql.gz | mysql creaseos` and test a restore before you rely on it. Documents in the document bucket are not covered: enable bucket versioning or replication on R2.

## Production checklist
- The application's DB user should have no UPDATE or DELETE on `ledger_*` tables (they are append-only by design).
- Flyway runs on start with the application user; give it DDL rights, or run migrations separately with a different user.
- Razorpay `live` mode, per-association keys and webhook secrets come from the environment (docs/finance.md); the live order call needs a first test with a real account.
- Remove `BOOTSTRAP_ADMIN_PASSWORD`, keep `SPRING_PROFILES_ACTIVE` empty.
