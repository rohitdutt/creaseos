package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.inningshq.creaseos.org.OrgDtos.CreateOrgRequest;
import com.inningshq.creaseos.org.OrgService;
import com.inningshq.creaseos.org.OrgType;
import com.inningshq.creaseos.security.MembershipStatus;
import com.inningshq.creaseos.security.OrgMembership;
import com.inningshq.creaseos.security.OrgMembershipRepository;
import com.inningshq.creaseos.security.PlatformAdmins;
import com.inningshq.creaseos.security.Role;
import com.inningshq.creaseos.support.ApiTestSupport;
import com.inningshq.creaseos.support.ApiTestSupport.TestUser;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Platform-wide powers come from platform_admins only, never from a role inside some organisation. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PlatformAdminTests {

	@Autowired
	MockMvc mvc;
	@Autowired
	OrgService orgService;
	@Autowired
	OrgMembershipRepository memberships;
	@Autowired
	PlatformAdmins platformAdmins;
	@Autowired
	EntityManager em;

	ApiTestSupport api;
	String s;

	@BeforeEach
	void setUp() {
		api = new ApiTestSupport(mvc);
		s = ApiTestSupport.unique("p");
	}

	UUID org(String code, OrgType type, UUID parent) {
		return orgService.createUnchecked(new CreateOrgRequest(code, code, type, parent, "Indore", null, null)).id();
	}

	OrgMembership grant(TestUser u, UUID orgId, Role role) {
		OrgMembership m = new OrgMembership();
		m.setUserId(u.id());
		m.setOrgId(orgId);
		m.setRole(role);
		return memberships.saveAndFlush(m);
	}

	static String top(String code) {
		return "{\"code\":\"" + code + "\",\"name\":\"Top\",\"orgType\":\"STATE\",\"city\":\"Bhopal\"}";
	}

	@Test
	void superAdminInAnOrganisationHasNoPlatformPowers() throws Exception {
		UUID board = org("board_" + s, OrgType.STATE, null);
		UUID division = org("div_" + s, OrgType.DIVISION, board);
		TestUser superAdmin = api.registerAndLogin("Board Super");
		grant(superAdmin, board, Role.SUPER_ADMIN);

		api.postJson("/api/v1/orgs", top("a_" + s), superAdmin).andExpect(status().isForbidden());
		api.get("/api/v1/admin/outbox", superAdmin).andExpect(status().isForbidden());
		api.patchJson("/api/v1/orgs/" + division + "/reparent", "{\"newParentId\":null}", superAdmin)
				.andExpect(status().isForbidden());
	}

	@Test
	void platformAdminHasPlatformPowersButNoBoardAccess() throws Exception {
		UUID otherBoard = org("other_" + s, OrgType.STATE, null);
		TestUser operator = api.registerAndLogin("Operator");
		platformAdmins.add(operator.id());
		platformAdmins.add(operator.id());

		api.postJson("/api/v1/orgs", top("b_" + s), operator).andExpect(status().isCreated());
		api.get("/api/v1/admin/outbox", operator).andExpect(status().isOk());
		api.get("/api/v1/orgs/" + otherBoard + "/memberships", operator).andExpect(status().isForbidden());
		assertThat(platformAdmins.all()).filteredOn(a -> a.userId().equals(operator.id()))
				.singleElement().satisfies(a -> assertThat(a.phone()).isEqualTo(operator.phone()));
	}

	@Test
	void revokingSuperAdminMembershipLeavesPlatformRights() throws Exception {
		UUID board = org("rev_" + s, OrgType.STATE, null);
		TestUser operator = api.registerAndLogin("Operator");
		OrgMembership m = grant(operator, board, Role.SUPER_ADMIN);
		platformAdmins.add(operator.id());

		mvc.perform(delete("/api/v1/orgs/" + board + "/memberships/" + m.getId())
				.header("Authorization", "Bearer " + operator.token())).andExpect(status().isNoContent());

		assertThat(platformAdmins.contains(operator.id())).isTrue();
	}

	@Test
	void upgradeCopiesEachActiveSuperAdminOnce() throws Exception {
		UUID one = org("one_" + s, OrgType.STATE, null);
		UUID two = org("two_" + s, OrgType.STATE, null);
		TestUser twice = api.registerAndLogin("Twice");
		TestUser revoked = api.registerAndLogin("Revoked");
		TestUser admin = api.registerAndLogin("Admin");
		grant(twice, one, Role.SUPER_ADMIN);
		grant(twice, two, Role.SUPER_ADMIN);
		OrgMembership gone = grant(revoked, one, Role.SUPER_ADMIN);
		gone.setStatus(MembershipStatus.REVOKED);
		memberships.saveAndFlush(gone);
		grant(admin, one, Role.ORG_ADMIN);

		String sql = new ClassPathResource("db/migration/V9__platform_admins.sql").getContentAsString(StandardCharsets.UTF_8);
		String copy = Arrays.stream(sql.split(";")).map(String::trim)
				.filter(x -> x.startsWith("INSERT INTO platform_admins")).findFirst().orElseThrow();
		// the test database already ran the migration, so empty the table before replaying the copy
		em.createNativeQuery("DELETE FROM platform_admins").executeUpdate();
		em.createNativeQuery(copy).executeUpdate();

		assertThat(platformAdmins.contains(twice.id())).isTrue();
		assertThat(platformAdmins.contains(revoked.id())).isFalse();
		assertThat(platformAdmins.contains(admin.id())).isFalse();
	}
}
