package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.inningshq.creaseos.org.OrgClosureRepository;
import com.inningshq.creaseos.org.OrgDtos.CreateOrgRequest;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.org.OrgService;
import com.inningshq.creaseos.org.OrgType;
import com.inningshq.creaseos.security.OrgMembership;
import com.inningshq.creaseos.security.OrgMembershipRepository;
import com.inningshq.creaseos.security.Role;
import com.inningshq.creaseos.support.ApiTestSupport;
import com.inningshq.creaseos.support.ApiTestSupport.TestUser;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** The full pyramid: schools and clubs under IDCA, then IDCA moved under MPCA with zero schema or code changes. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class OrgHierarchyRbacTests {

	@Autowired
	MockMvc mvc;
	@Autowired
	OrgService orgService;
	@Autowired
	OrgRepository orgs;
	@Autowired
	OrgClosureRepository closure;
	@Autowired
	OrgMembershipRepository memberships;
	@Autowired
	com.inningshq.creaseos.security.PlatformAdmins platformAdmins;

	UUID org(String code, OrgType type, UUID parent) {
		return orgService.createUnchecked(new CreateOrgRequest(code, code, type, parent, "Indore", null, null)).id();
	}

	void grant(TestUser u, UUID orgId, Role role) {
		OrgMembership m = new OrgMembership();
		m.setUserId(u.id());
		m.setOrgId(orgId);
		m.setRole(role);
		memberships.saveAndFlush(m);
	}

	@Test
	void pyramidReparentingAndScopedAccess() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("t");
		String idcaCode = "idca_" + s, clubA = "club_a_" + s, schoolX = "school_x_" + s, schoolY = "school_y_" + s,
				mpcaCode = "mpca_" + s;
		UUID idca = org(idcaCode, OrgType.DIVISION, null);
		UUID club = org(clubA, OrgType.CLUB, idca);
		UUID sx = org(schoolX, OrgType.SCHOOL, idca);
		UUID sy = org(schoolY, OrgType.SCHOOL, idca);

		TestUser idcaAdmin = api.registerAndLogin("IDCA Admin");
		TestUser coordX = api.registerAndLogin("Coordinator X");
		TestUser mgrA = api.registerAndLogin("Manager A");
		grant(idcaAdmin, idca, Role.ORG_ADMIN);
		grant(coordX, sx, Role.SCHOOL_COORDINATOR);
		grant(mgrA, club, Role.CLUB_MANAGER);

		// institution roles reach their own institution only; the division admin reaches everything below
		api.get("/api/v1/orgs/" + sx + "/memberships", coordX).andExpect(status().isOk());
		api.get("/api/v1/orgs/" + sy + "/memberships", coordX).andExpect(status().isForbidden());
		api.get("/api/v1/orgs/" + club + "/memberships", coordX).andExpect(status().isForbidden());
		api.get("/api/v1/orgs/" + sx + "/memberships", mgrA).andExpect(status().isForbidden());
		api.get("/api/v1/orgs/" + sy + "/memberships", idcaAdmin).andExpect(status().isOk());
		api.get("/api/v1/orgs/" + club + "/memberships", idcaAdmin).andExpect(status().isOk());
		// a club manager cannot administer: granting roles is admin-only
		api.postJson("/api/v1/orgs/" + club + "/memberships",
				"{\"userId\":\"" + coordX.id() + "\",\"role\":\"COACH\"}", mgrA).andExpect(status().isForbidden());

		// MPCA exists above, its super admin has no reach into IDCA yet
		UUID mpca = org(mpcaCode, OrgType.STATE, null);
		TestUser mpcaSuper = api.registerAndLogin("MPCA Super Admin");
		grant(mpcaSuper, mpca, Role.SUPER_ADMIN);
		api.get("/api/v1/orgs/" + club + "/memberships", mpcaSuper).andExpect(status().isForbidden());
		api.get("/api/v1/orgs/" + idca + "/memberships", mpcaSuper).andExpect(status().isForbidden());

		// the IDCA admin alone cannot move IDCA under MPCA (needs authority over the new parent too)
		api.patchJson("/api/v1/orgs/" + idca + "/reparent", "{\"newParentId\":\"" + mpca + "\"}", idcaAdmin)
				.andExpect(status().isForbidden());
		TestUser federation = api.registerAndLogin("Federation Admin");
		grant(federation, idca, Role.ORG_ADMIN);
		grant(federation, mpca, Role.ORG_ADMIN);
		api.patchJson("/api/v1/orgs/" + idca + "/reparent", "{\"newParentId\":\"" + mpca + "\"}", federation)
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.orgPath").value(mpcaCode + "." + idcaCode));

		// immediate effect: MPCA super admin now reaches IDCA and every club and school below it
		api.get("/api/v1/orgs/" + idca + "/memberships", mpcaSuper).andExpect(status().isOk());
		api.get("/api/v1/orgs/" + club + "/memberships", mpcaSuper).andExpect(status().isOk());
		api.get("/api/v1/orgs/" + sx + "/memberships", mpcaSuper).andExpect(status().isOk());
		api.get("/api/v1/orgs/" + sy + "/memberships", mpcaSuper).andExpect(status().isOk());
		// unrelated scopes did not widen
		api.get("/api/v1/orgs/" + sy + "/memberships", coordX).andExpect(status().isForbidden());
		api.get("/api/v1/orgs/" + mpca + "/memberships", idcaAdmin).andExpect(status().isForbidden());

		// paths and closure were rewritten for the whole subtree
		assertThat(orgs.findById(club).orElseThrow().getOrgPath()).isEqualTo(mpcaCode + "." + idcaCode + "." + clubA);
		assertThat(orgs.findById(sx).orElseThrow().getParentOrgId()).isEqualTo(idca);
		assertThat(closure.depth(mpca, club)).isEqualTo(2);
		assertThat(closure.depth(mpca, idca)).isEqualTo(1);
		assertThat(closure.depth(idca, club)).isEqualTo(1);
		assertThat(closure.depth(club, club)).isZero();

		// tree for the MPCA admin nests mpca -> idca -> clubs and schools
		api.get("/api/v1/orgs/tree", mpcaSuper).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].code").value(mpcaCode))
				.andExpect(jsonPath("$.data[0].children[0].code").value(idcaCode))
				.andExpect(jsonPath("$.data[0].children[0].children.length()").value(3));

		// cycles and invalid parents are rejected
		TestUser root = api.registerAndLogin("Root");
		grant(root, mpca, Role.SUPER_ADMIN);
		api.patchJson("/api/v1/orgs/" + mpca + "/reparent", "{\"newParentId\":\"" + idca + "\"}", root)
				.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("ORG_CYCLE"));
		api.patchJson("/api/v1/orgs/" + sx + "/reparent", "{\"newParentId\":\"" + club + "\"}", root)
				.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("INVALID_PARENT"));

		// moving a school to a different division updates only that branch
		UUID idca2 = org("idca2_" + s, OrgType.DIVISION, mpca);
		api.patchJson("/api/v1/orgs/" + sx + "/reparent", "{\"newParentId\":\"" + idca2 + "\"}", root)
				.andExpect(status().isOk());
		assertThat(closure.depth(idca, sx)).isEqualTo(-1);
		assertThat(closure.depth(idca2, sx)).isEqualTo(1);
		assertThat(closure.depth(mpca, sx)).isEqualTo(2);
		assertThat(orgs.findById(sx).orElseThrow().getOrgPath()).isEqualTo(mpcaCode + ".idca2_" + s + "." + schoolX);
	}

	@Test
	void topLevelOrgsNeedPlatformAdminAndChildrenNeedAdminOfParent() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("c");
		UUID idca = org("idca_" + s, OrgType.DIVISION, null);
		TestUser admin = api.registerAndLogin("Org Admin");
		TestUser superAdmin = api.registerAndLogin("Super");
		TestUser nobody = api.registerAndLogin("Nobody");
		grant(admin, idca, Role.ORG_ADMIN);
		grant(superAdmin, idca, Role.SUPER_ADMIN);

		String top = "{\"code\":\"top_" + s + "\",\"name\":\"Top\",\"orgType\":\"STATE\",\"city\":\"Bhopal\"}";
		api.postJson("/api/v1/orgs", top, nobody).andExpect(status().isForbidden());
		api.postJson("/api/v1/orgs", top, admin).andExpect(status().isForbidden());
		api.postJson("/api/v1/orgs", top, superAdmin).andExpect(status().isForbidden());
		platformAdmins.add(superAdmin.id());
		api.postJson("/api/v1/orgs", top, superAdmin).andExpect(status().isCreated());

		String child = "{\"code\":\"club_" + s + "\",\"name\":\"Colts\",\"orgType\":\"CLUB\",\"city\":\"Indore\",\"parentOrgId\":\"" + idca + "\"}";
		api.postJson("/api/v1/orgs", child, nobody).andExpect(status().isForbidden());
		api.postJson("/api/v1/orgs", child, admin).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.orgPath").value("idca_" + s + ".club_" + s));
		api.postJson("/api/v1/orgs", child, admin).andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.code").value("ORG_CODE_TAKEN"));
		api.postJson("/api/v1/orgs", "{\"code\":\"Bad Code\",\"name\":\"x\",\"orgType\":\"CLUB\",\"city\":\"x\"}", superAdmin)
				.andExpect(status().isBadRequest());

		// only a super admin may hand out SUPER_ADMIN
		api.postJson("/api/v1/orgs/" + idca + "/memberships", "{\"userId\":\"" + nobody.id() + "\",\"role\":\"SUPER_ADMIN\"}", admin)
				.andExpect(status().isForbidden());
		api.postJson("/api/v1/orgs/" + idca + "/memberships", "{\"userId\":\"" + nobody.id() + "\",\"role\":\"SCORER\"}", admin)
				.andExpect(status().isCreated());
	}
}
