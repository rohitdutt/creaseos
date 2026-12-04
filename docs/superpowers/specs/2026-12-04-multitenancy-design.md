# creaseos: multi-tenancy and scaling design

Date: 2026-12-04. Status: approved to plan ("go without sending SMS or WhatsApp"). Nothing here is built yet.

Marking: **[Decided]** was said or picked by the product owner. **[Proposal]** is the author's call and can be changed.

## Intent
- **[Decided]** The system must be multi-tenant and scalable. Customers may be several state cricket boards, or several smaller boards such as IDCA.
- **[Decided]** A parent board sees what is below it (MPCA sees IDCA and the rest). A child board's login sees its own tournaments, clubs, teams and so on, not its parent's or siblings'.
- **[Decided]** Approach 1 below: one database, every record tagged with its space.
- **[Decided]** Unrelated boards never interact: no entering each other's tournaments, shared rosters or shared grounds.
- **[Decided]** A new board's player record links to a login only after a one-time code confirms the owner.
- **[Decided]** No SMS or WhatsApp sending: no budget.
- **[Proposal]** The code is a claim code handed over in person (see People in more than one space).

## Goals
- No signed-in user of one space can read or change another space's private data, even if a role check is missing.
- Today's downward visibility inside a space keeps working.
- The backend runs as several copies; live-match traffic is handled by adding copies.
- Existing data survives the upgrade, with existing ids and player codes unchanged.

## Non-goals
Database per customer, sharding, read replicas (until a load test shows a need), billing, self-service sign-up of boards, per-board domains or branding, Kubernetes, support-staff access into a board's data.

## Anti-goals
- Isolation that depends on developers remembering a filter.
- A board learning that a person is registered with an unrelated board.

## Constraints
Spring Boot 4.2, Java 25, MySQL 8 (no row-level security), Flyway, Redis optional at runtime (must stay optional), React web, single-host Docker Compose today. `ledger_*` tables are append-only and the production DB user has no UPDATE/DELETE on them.

## Approaches
| | What | Trade-off |
|---|---|---|
| 1. Shared database, `tenant_id` on every tenant-owned row **(picked)** | Automatic filtering on top of role checks | One system to operate. Native queries need hand-written filters. |
| 2. Database per space | Physical separation | Strongest isolation; migrations, routing and operations multiply per board. |
| 3. Keep today's model, harden permissions | No schema change | Quickest, but one missed check leaks data. |

1 was picked for a real safety net without multiplying operations.

## Model
- A **space** (tenant) is one organisation tree. New table `tenants(id, code, name, root_org_id, player_code_prefix, status)`. Each organisation belongs to exactly one space.
- Visibility inside a space is unchanged: `org_closure` plus roles. Spaces are never visible to each other.
- **[Proposal]** A small board with no state board above it is the root of its own space.
- **[Proposal]** A board's organiser views also list tournaments hosted *above* it that its institutions have entered (today only tournaments hosted at or below it are listed).

### Tables
- Global: `users`, `tenants`, new `platform_admins(user_id)`, and `payee_tax_profiles` (**[Proposal]** a PAN belongs to the person; each board still computes TDS from its own payments).
- Tagged with `tenant_id NOT NULL`: every other table, including `org_closure`, `outbox_events` and `player_code_seq`.
- Unique keys that become per space: `organizations.code`, `players.user_id`, `players.aadhaar_hmac`. `player_code`, `qr_token` and payment-gateway ids stay globally unique.
- **[Proposal]** `player_code_prefix` is unique across spaces and fixed once set. It is chosen when a space is created; on upgrade the space holding the existing `MP` codes keeps `MP`.
- Moving organisations (`reparent`) works only inside one space; making a subtree top-level is rejected. Existing tests that expect otherwise are rewritten.
- Main parent/child foreign keys become composite `(tenant_id, id)` so the database itself refuses a cross-space reference.
- Indexes used by list queries lead with `tenant_id`.

### Blocking cross-board links
Adding a team, submitting or approving a roster entry, and assigning a venue or official require everything involved to be in the same space; another space's record answers 404. The code allows several of these today.

## Enforcement
- Hibernate discriminator multi-tenancy (`@TenantId`) on every tagged entity, so repository, JPQL and by-id lookups are filtered and inserts are stamped.
- Native SQL is not filtered by Hibernate. Each native query takes the space id explicitly. A build test fails on any native query against a tagged table without `tenant_id`, and on any tagged table whose entity lacks `@TenantId`.
- No space in context means the query fails. There is no "all spaces" default.
- Crossing spaces is only possible through one small, named component used by: sign-in, public routes, the payment webhook, the outbox processor, platform administration, bootstrap and seeders.
- A request for another space's record answers 404.

### How a request gets its space
| Caller | Source |
|---|---|
| Signed-in user | A `tid` claim in the access token, checked against an active membership or player record. **[Proposal]** Users with several spaces switch with `POST /auth/switch-space`; the web shows a switcher only then. A user with none gets a token without `tid` and can reach only their account. |
| Public route with an id | The space is looked up from the tournament, match or organisation id, then applied. |
| Public tournament list | **[Proposal]** Published tournaments from all spaces, each labelled with its board, filterable with `?space=code`. Published data is public already. |
| Paying a board one does not belong to (`POST /finance/orders`) | Keeps working. The space comes from the target organisation through the cross-space component; the payer can read back only their own payments. |
| Razorpay webhook | From the stored transaction for the order id; the signature is then checked with the account of the organisation on that transaction, as today. **[Proposal]** An organisation without its own account may use its space root's account. The platform-wide `default-account` is accepted only for the original space, so a new board never collects into someone else's account. |
| Outbox | Each row carries `tenant_id`; the handler runs inside it. |

## People in more than one space
**[Decided]** Linking needs a one-time code. **[Proposal]** The rest of this section.
- One login per phone number across the system; one separate player record per space.
- A player record carries its own `full_name`, contact phone and email, date of birth, documents and verification. Boards never share profile data.
- `players.user_id` becomes nullable. **Every new registration starts unlinked**, whether or not the phone already has a login, so a board cannot tell the difference. Registration never creates, changes or reports on a login.
- A player's organisations move from `PLAYER`-role memberships (keyed by user) to a `player_affiliations(tenant_id, player_id, org_id, status)` table, so unlinked players work like any other. Only active rows count.
- To link: board staff generate a claim code for a player and hand it to them in person (shown once, printable). The player signs in, or creates a login, and enters it; that signed-in login is linked to the record. Nothing is sent, and the phone number is not treated as proof of identity.
- Codes are random (at least 10 characters from an unambiguous alphabet), stored only as a hash, single use, valid 7 days, replaceable by staff, and attempts are rate limited per login and per address. Who generated and who claimed each code is recorded.
- A login that is already linked to another player record in the same space is refused.
- Staff can remove a wrong link.
- Phone numbers are unique among a space's players (`409` within the space only).
- A changed phone number removes the link until verified again.
- Existing player records keep their current links.

## Platform administration
- Platform powers (create a space with its root organisation and first admin, outbox dead letters) require a row in `platform_admins`. `isSuperAdminAnywhere` is removed.
- `SUPER_ADMIN` and `ORG_ADMIN` memberships have power only inside their space.
- Top-level organisations are created only by creating a space.
- **[Proposal]** API only in this project; no platform-admin screens.

## Upgrading existing data
0. Run a read-only report: which top-level organisations exist, and any rows that link two of them (teams, rosters, player memberships, venues, officials). Trees that belong together are moved under one root now, because they cannot be afterwards. Remaining cross-links are corrected by hand; the upgrade refuses to run while any exist.
1. Back up (MySQL DDL cannot be rolled back).
2. Add tables and nullable `tenant_id`; create one space per existing top-level organisation.
3. Backfill through `org_closure`; players through their memberships (revoked ones count only when there is no active one). Copy name, phone and email onto player records and create their affiliation rows. Abort with a report if any row resolves to zero or several spaces.
4. Current `SUPER_ADMIN` holders become platform admins; the upgrade logs the list so extras can be removed.
5. Set `NOT NULL`, swap unique keys and foreign keys. Run with a user allowed to alter and backfill `ledger_*`.
Existing document storage keys stay; new ones are prefixed `tenants/{id}/`. Everyone signs in again once.

## Scaling
- Rate limits move to Redis (per client address), falling back to today's in-memory limiter when Redis is down.
- Caddy balances across several backend copies; Compose runs more than one. The outbox (SKIP LOCKED) and live scores (Redis pub/sub) already support this. With Redis down, viewers on other copies lag until their next read, as today.
- Page the growing lists (players, rosters, tournaments, public tournaments) with `limit` and a cursor; the web loads more on demand.
- Database connection pool size is configurable and documented against the number of copies.
- **[Proposal]** Load-test target: 20 simultaneous live matches, 5,000 concurrent viewers, 95th percentile under 300 ms for scorecard reads and 500 ms for ball uploads, on two backend copies. Larger machines or read replicas are decided from the results.

## Testing
- A two-space integration suite calls every authenticated endpoint as space A with space B's ids and expects 404 or 403 and no change.
- The guard test described under Enforcement.
- Upgrade test: migrate a seeded pre-change database and compare row counts and ownership.
- All existing tests keep passing.

## Delivery order
Each step is releasable.
1. Platform admins split from board admins.
2. Spaces, tagging, enforcement and upgrade.
3. People in more than one space.
4. Web: space switcher, board labels and filter, entered tournaments.
5. Scaling and load test.

## Later, not in this project
Moving an existing space under another (a small board whose state board joins afterwards). Nothing above prevents it, but it needs its own design: duplicate people and codes, and append-only ledger rows.

## Left to the builder
Names of classes and endpoints not fixed above, cursor format, how the guard test inspects queries, load-test tool.
