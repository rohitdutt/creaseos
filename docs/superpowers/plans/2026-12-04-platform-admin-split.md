# Platform Admin Split Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Platform-wide powers come only from a `platform_admins` table, never from holding `SUPER_ADMIN` in some organisation.

**Architecture:** A Flyway migration adds the table and copies in current active `SUPER_ADMIN` holders. One component, `PlatformAdmins`, answers the question; `isSuperAdminAnywhere` is removed.

**Tech Stack:** Java 25, Spring Boot 4.2, MySQL 8, Flyway, JUnit 5 with MockMvc.

**Spec:** `docs/superpowers/specs/2026-12-04-multitenancy-design.md` (delivery order step 1 of 5; steps 2 to 5 get their own plans).

## Global Constraints
- "Platform powers (create a space with its root organisation and first admin, outbox dead letters) require a row in `platform_admins`. `isSuperAdminAnywhere` is removed." Space creation itself is step 2; here the gate covers creating a top-level organisation, making a subtree top-level, and the outbox endpoints.
- "`SUPER_ADMIN` and `ORG_ADMIN` memberships have power only inside their space."
- "Current `SUPER_ADMIN` holders become platform admins; the upgrade logs the list so extras can be removed."
- API only; no platform-admin screens, and no endpoint to manage platform admins (removal is documented SQL).
- No SMS or WhatsApp dependency.
- Before Task 1: the uncommitted redesign work must be committed on its own branch, with the owner's approval. Commit steps below also need that approval.
- Tests need a MySQL 8 database. Throwaway one:
  `docker run -d --rm --name creaseos-testdb -e MYSQL_DATABASE=creaseos -e MYSQL_USER=creaseos -e MYSQL_PASSWORD=creaseos -e MYSQL_ROOT_PASSWORD=root -p 127.0.0.1:33999:3306 mysql:8.0`
  then, in `backend/`, `export DB_URL='jdbc:mysql://127.0.0.1:33999/creaseos?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true'`.

## Review Focus
- A person granted `SUPER_ADMIN` after the upgrade expects board powers only: no top-level organisations, no outbox (Task 1).
- Revoking someone's `SUPER_ADMIN` membership does not remove platform rights; operators must be told so (Task 1 test, Task 2 docs).
- A person with several `SUPER_ADMIN` rows must not make the upgrade fail on a duplicate key (Task 1).
- A revoked `SUPER_ADMIN` must not come back as a platform admin (Task 1).
- A removed platform admin whose bootstrap variables are still set must not be restored by a restart (Task 2).

---

### Task 1: Table, gate and upgrade

**Files:**
- Create: `backend/src/main/resources/db/migration/V9__platform_admins.sql`
- Create: `backend/src/main/java/com/inningshq/creaseos/security/PlatformAdmins.java`
- Modify: `org/OrgService.java` (`create`, `reparent`), `outbox/OutboxAdminController.java` (`require`), `security/OrgScopeEvaluator.java` (delete `isSuperAdminAnywhere`), all under `backend/src/main/java/com/inningshq/creaseos/`
- Test: create `backend/src/test/java/com/inningshq/creaseos/PlatformAdminTests.java`; modify `OrgHierarchyRbacTests.java`, `NoticesAndOutboxTests.java`

**Interfaces:**
- Produces: `@Component PlatformAdmins` with
  `boolean contains(UUID userId)`,
  `void require(UUID userId)` (403 `FORBIDDEN`, "Platform administrator access is required"),
  `void add(UUID userId)` (transactional, idempotent),
  `List<Admin> all()` where `record Admin(UUID userId, String phone)`.
- Table: `platform_admins(user_id BINARY(16) PRIMARY KEY, created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6))`, foreign key to `users(id)` `ON DELETE CASCADE`.

- [ ] **Step 1: Write the failing tests** in `PlatformAdminTests` (same annotations and `org`/`grant` helpers as `OrgHierarchyRbacTests`; `top(code)` builds a `STATE` create body with no parent):

```java
@Test
void superAdminInAnOrganisationHasNoPlatformPowers() throws Exception {
    // superAdmin: Role.SUPER_ADMIN granted on a fresh top-level org
    api.postJson("/api/v1/orgs", top("a_" + s), superAdmin).andExpect(status().isForbidden());
    api.get("/api/v1/admin/outbox", superAdmin).andExpect(status().isForbidden());
    api.patchJson("/api/v1/orgs/" + childDivision + "/reparent", "{\"newParentId\":null}", superAdmin)
            .andExpect(status().isForbidden());
}

@Test
void platformAdminHasPlatformPowersButNoBoardAccess() throws Exception {
    platformAdmins.add(operator.id());
    platformAdmins.add(operator.id()); // idempotent
    api.postJson("/api/v1/orgs", top("b_" + s), operator).andExpect(status().isCreated());
    api.get("/api/v1/admin/outbox", operator).andExpect(status().isOk());
    api.get("/api/v1/orgs/" + otherBoard + "/memberships", operator).andExpect(status().isForbidden());
}

@Test
void revokingSuperAdminMembershipLeavesPlatformRights() throws Exception {
    // operator has SUPER_ADMIN on a board and a platform_admins row; revoke the membership through the API
    assertThat(platformAdmins.contains(operator.id())).isTrue();
}

@Test
void upgradeCopiesEachActiveSuperAdminOnce() throws Exception {
    // twice: SUPER_ADMIN on two orgs. revoked: SUPER_ADMIN row with MembershipStatus.REVOKED. admin: ORG_ADMIN only.
    // Execute the INSERT statement read from classpath:db/migration/V9__platform_admins.sql.
    assertThat(platformAdmins.contains(twice.id())).isTrue();
    assertThat(platformAdmins.contains(revoked.id())).isFalse();
    assertThat(platformAdmins.contains(admin.id())).isFalse();
}
```

- [ ] **Step 2: Run to verify failure.** `mvn -B -q test -Dtest=PlatformAdminTests`. Expected: compilation failure, `PlatformAdmins` not found.
- [ ] **Step 3: Write `V9__platform_admins.sql`:** the table above, then `INSERT INTO platform_admins (user_id) SELECT DISTINCT user_id FROM org_memberships WHERE role = 'SUPER_ADMIN' AND status = 'ACTIVE';`
- [ ] **Step 4: Implement `PlatformAdmins`** with native SQL through `EntityManager`, as `OrgScopeEvaluator` does.
- [ ] **Step 5: Switch the callers.** `OrgService.create` with no parent and `OutboxAdminController.require` call `platformAdmins.require`. `OrgService.reparent` with `newParentId == null` keeps `requireAdminister(callerId, orgId)` and replaces the `SUPER_ADMIN` check with `platformAdmins.require`. Delete `isSuperAdminAnywhere`. Granting and revoking `SUPER_ADMIN` memberships are unchanged.
- [ ] **Step 6: Update old tests.** In `OrgHierarchyRbacTests.topLevelOrgsNeedSuperAdminAndChildrenNeedAdminOfParent`, rename to `topLevelOrgsNeedPlatformAdminAndChildrenNeedAdminOfParent`, expect 403 for `superAdmin` posting `top`, then `platformAdmins.add(superAdmin.id())` and expect 201. In `NoticesAndOutboxTests.outboxDeliversRetries...`, add `platformAdmins.add(root.id())` after the grants.
- [ ] **Step 7: Run all tests.** `mvn -B -q test`. Expected: exit 0. (`BootstrapAndDemoSeedTests.bootstrapAdminCanCreateTopLevelOrgs...` fails until Task 2; it is the only permitted failure here.)
- [ ] **Step 8: Commit** `feat: gate platform powers on platform_admins`.

### Task 2: Bootstrap, demo data, startup list and docs

**Files:**
- Modify: `bootstrap/BootstrapAdminRunner.java`, `bootstrap/DemoDataSeeder.java`
- Create: `bootstrap/PlatformAdminReport.java` (all three under `backend/src/main/java/com/inningshq/creaseos/`)
- Modify: `docs/operations.md`
- Test: `backend/src/test/java/com/inningshq/creaseos/BootstrapAndDemoSeedTests.java`

**Interfaces:**
- Consumes: `PlatformAdmins.add`, `contains`, `all` from Task 1.
- Produces: `@Component PlatformAdminReport implements ApplicationRunner`, ordered after the bootstrap and seed runners; logs at INFO "Platform administrators (n): <phone> (<userId>), ..." on every start.

- [ ] **Step 1: Write the failing tests** in `BootstrapAndDemoSeedTests`:

```java
// in the existing test, after the SUPER_ADMIN assertion
assertThat(platformAdmins.contains(admin.getId())).isTrue();
assertThat(platformAdmins.contains(users.findByPhone("+919000000001").orElseThrow().getId())).isTrue();
assertThat(platformAdmins.contains(users.findByPhone("+919000000002").orElseThrow().getId())).isFalse();

@Test
void restartDoesNotRestoreARemovedPlatformAdmin() throws Exception {
    // delete the bootstrap admin's platform_admins row, then bootstrapRunner.run(new DefaultApplicationArguments())
    assertThat(platformAdmins.contains(admin.getId())).isFalse();
    platformAdmins.add(admin.getId()); // this class commits its data: put it back
}
```

- [ ] **Step 2: Run to verify failure.** `mvn -B -q test -Dtest=BootstrapAndDemoSeedTests` against a freshly recreated database. Expected: FAIL on the first new assertion.
- [ ] **Step 3: Implement.** `BootstrapAdminRunner` calls `platformAdmins.add` only on the path that creates the `SUPER_ADMIN` membership (the early return stays first). `DemoDataSeeder.seed` adds the user `+919000000001`. Add `PlatformAdminReport`.
- [ ] **Step 4: Document in `docs/operations.md`:** platform admins are separate from `SUPER_ADMIN`; revoking a membership does not remove them; after upgrading, read the startup list and remove extras with
  `DELETE p FROM platform_admins p JOIN users u ON u.id = p.user_id WHERE u.phone = '+91...';`
  Note that an existing dev database gets the demo admin through the upgrade copy.
- [ ] **Step 5: Run all tests** on a freshly recreated database. `mvn -B -q test`. Expected: exit 0, no failures.
- [ ] **Step 6: Commit** `feat: bootstrap and report platform administrators`.
