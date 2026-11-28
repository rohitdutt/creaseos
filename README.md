# creaseos

Multi-tenant cricket association platform (schools and clubs, IDCA, MPCA).

Layout: `backend/` (Spring Boot 4.2, Java 25, MySQL, Flyway), `web/`, `infra/` and `docs/` (later phases).

## Backend: local run and tests
Needs Java 25 and a MySQL 8.x database. Defaults match:

```sql
create database creaseos character set utf8mb4;
create user 'creaseos'@'%' identified by 'creaseos';
grant all on creaseos.* to 'creaseos'@'%';
```
Override with `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`. Then `cd backend && mvn test`.
Flyway applies `backend/src/main/resources/db/migration` at startup. Tests use the configured MySQL (CI uses a MySQL 8.4 service container).

## Running the API
Set `JWT_SECRET` (at least 32 bytes) before `mvn spring-boot:run`; tests use a fixed test secret via the `test` profile.
Phase 1 endpoints: `/api/v1/auth/{register,login,refresh,me}`, `/api/v1/orgs` (create, `/tree`, `/{id}/reparent`, `/{id}/memberships`).
Org hierarchy on MySQL: `organizations.parent_org_id` is the source of truth, `org_closure` (ancestor, descendant, depth) drives access checks, `org_path` is display only.
