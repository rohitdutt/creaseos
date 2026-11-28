package com.inningshq.creaseos;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.inningshq.creaseos.org.OrgDtos.CreateOrgRequest;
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

/** One deduplicated player on a school side, a club side and a division squad in the same season, but never two clubs. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RosterEligibilityTests {

	@Autowired
	MockMvc mvc;
	@Autowired
	OrgService orgService;
	@Autowired
	OrgMembershipRepository memberships;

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

	String season(ApiTestSupport api, UUID orgId, String name, TestUser admin) throws Exception {
		String year = name.substring(0, 4);
		String body = "{\"name\":\"" + name + "\",\"startDate\":\"" + year + "-04-01\",\"endDate\":\"" + (Integer.parseInt(year) + 1)
				+ "-03-31\",\"ageCutoffDate\":\"" + year + "-09-01\",\"active\":true}";
		return ApiTestSupport.read(api.postJson("/api/v1/orgs/" + orgId + "/seasons", body, admin).andExpect(status().isCreated()),
				"$.data.id");
	}

	static String roster(String player, UUID org, String tier, String season, String age) {
		return "{\"playerId\":\"" + player + "\",\"memberOrgId\":\"" + org + "\",\"affiliationTier\":\"" + tier
				+ "\",\"seasonId\":\"" + season + "\",\"ageGroup\":\"" + age + "\"}";
	}

	String newPlayer(ApiTestSupport api, UUID orgId, TestUser by, String dob) throws Exception {
		String body = "{\"orgId\":\"" + orgId + "\",\"fullName\":\"Test Player\",\"phone\":\"" + ApiTestSupport.randomPhone()
				+ "\",\"dateOfBirth\":\"" + dob + "\",\"gender\":\"MALE\"}";
		return ApiTestSupport.read(api.postJson("/api/v1/players", body, by).andExpect(status().isCreated()), "$.data.id");
	}

	@Test
	void samePlayerOnSchoolClubAndDivisionSidesButNotTwoClubs() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("r");
		UUID idca = org("idca_" + s, OrgType.DIVISION, null);
		UUID clubA = org("club_a_" + s, OrgType.CLUB, idca);
		UUID clubB = org("club_b_" + s, OrgType.CLUB, idca);
		UUID sx = org("school_x_" + s, OrgType.SCHOOL, idca);
		TestUser idcaAdmin = api.registerAndLogin("IDCA Admin");
		TestUser coordX = api.registerAndLogin("Coordinator X");
		TestUser mgrA = api.registerAndLogin("Manager A");
		TestUser mgrB = api.registerAndLogin("Manager B");
		TestUser selector = api.registerAndLogin("Selector");
		grant(idcaAdmin, idca, Role.ORG_ADMIN);
		grant(coordX, sx, Role.SCHOOL_COORDINATOR);
		grant(mgrA, clubA, Role.CLUB_MANAGER);
		grant(mgrB, clubB, Role.CLUB_MANAGER);
		grant(selector, idca, Role.SELECTOR);

		// every organization runs its own 2026-27 season, rosters key on the shared label
		String seasonSx = season(api, sx, "2026-27", idcaAdmin);
		String seasonA = season(api, clubA, "2026-27", idcaAdmin);
		String seasonB = season(api, clubB, "2026-27", idcaAdmin);
		String seasonIdca = season(api, idca, "2026-27", idcaAdmin);
		String seasonB2 = season(api, clubB, "2027-28", idcaAdmin);
		String seasonA2 = season(api, clubA, "2027-28", idcaAdmin);
		api.postJson("/api/v1/orgs/" + clubA + "/seasons", "{\"name\":\"2026-27\",\"startDate\":\"2026-04-01\",\"endDate\":\"2027-03-31\",\"ageCutoffDate\":\"2026-09-01\"}", idcaAdmin)
				.andExpect(status().isConflict());

		String player = newPlayer(api, sx, coordX, "2015-03-10");

		// school side: the school submits and approves its own
		api.postJson("/api/v1/rosters/submit", roster(player, sx, "SCHOOL", seasonSx, "U12"), mgrA).andExpect(status().isForbidden());
		String schoolRoster = ApiTestSupport.read(api.postJson("/api/v1/rosters/submit", roster(player, sx, "SCHOOL", seasonSx, "U12"), coordX)
				.andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("SUBMITTED")), "$.data.id");
		api.patchJson("/api/v1/rosters/" + schoolRoster + "/approve", "{}", coordX).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("APPROVED"));

		// club side: needs an administrator above the club to approve; the club only sees the player once approved
		api.get("/api/v1/players/" + player, mgrA).andExpect(status().isForbidden());
		String clubRoster = ApiTestSupport.read(api.postJson("/api/v1/rosters/submit", roster(player, clubA, "CLUB", seasonA, "U12"), mgrA)
				.andExpect(status().isCreated()), "$.data.id");
		api.patchJson("/api/v1/rosters/" + clubRoster + "/approve", "{}", mgrA).andExpect(status().isForbidden());
		api.patchJson("/api/v1/rosters/" + clubRoster + "/approve", "{}", idcaAdmin).andExpect(status().isOk());
		api.get("/api/v1/players/" + player, mgrA).andExpect(status().isOk());

		// a second club in the same season label and age group is rejected, even with another club's own season row
		api.postJson("/api/v1/rosters/submit", roster(player, clubB, "CLUB", seasonB, "U12"), mgrB).andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.code").value("ROSTER_CONFLICT"));
		api.postJson("/api/v1/rosters/submit", roster(player, clubA, "CLUB", seasonA, "U12"), mgrA).andExpect(status().isConflict());
		// the season must belong to the org or one of its parents
		api.postJson("/api/v1/rosters/submit", roster(player, clubA, "CLUB", seasonB, "U14"), mgrA).andExpect(status().isUnprocessableEntity())
				.andExpect(jsonPath("$.error.code").value("SEASON_NOT_APPLICABLE"));

		// division squad: selected by a selector, approved by an administrator
		api.postJson("/api/v1/rosters/submit", roster(player, idca, "DIVISION_REP", seasonIdca, "U12"), mgrA).andExpect(status().isForbidden());
		String divRoster = ApiTestSupport.read(api.postJson("/api/v1/rosters/submit", roster(player, idca, "DIVISION_REP", seasonIdca, "U12"), selector)
				.andExpect(status().isCreated()), "$.data.id");
		api.patchJson("/api/v1/rosters/" + divRoster + "/approve", "{}", selector).andExpect(status().isForbidden());
		api.patchJson("/api/v1/rosters/" + divRoster + "/approve", "{}", idcaAdmin).andExpect(status().isOk());
		api.postJson("/api/v1/rosters/submit", roster(player, idca, "SCHOOL", seasonIdca, "U12"), idcaAdmin).andExpect(status().isUnprocessableEntity())
				.andExpect(jsonPath("$.error.code").value("TIER_ORG_MISMATCH"));

		// listing is scoped
		api.get("/api/v1/rosters?orgId=" + clubA + "&affiliationTier=CLUB", idcaAdmin).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1));
		api.get("/api/v1/rosters?orgId=" + clubA, coordX).andExpect(status().isForbidden());

		// age cutoff: 14 on 2026-09-01 is too old for U12 and U14, fine for U16
		String older = newPlayer(api, sx, coordX, "2012-01-01");
		api.postJson("/api/v1/rosters/submit", roster(older, sx, "SCHOOL", seasonSx, "U12"), coordX).andExpect(status().isUnprocessableEntity())
				.andExpect(jsonPath("$.error.code").value("AGE_INELIGIBLE"));
		api.postJson("/api/v1/rosters/submit", roster(older, sx, "SCHOOL", seasonSx, "U14"), coordX).andExpect(status().isUnprocessableEntity());
		api.postJson("/api/v1/rosters/submit", roster(older, sx, "SCHOOL", seasonSx, "U16"), coordX).andExpect(status().isCreated());
		api.postJson("/api/v1/rosters/submit", roster(older, sx, "SCHOOL", seasonSx, "WOMEN_U19"), coordX).andExpect(status().isUnprocessableEntity());

		// a new season label allows a club move; a rejected entry frees the slot again
		String second = ApiTestSupport.read(api.postJson("/api/v1/rosters/submit", roster(player, clubB, "CLUB", seasonB2, "U14"), mgrB)
				.andExpect(status().isCreated()), "$.data.id");
		api.postJson("/api/v1/rosters/submit", roster(player, clubA, "CLUB", seasonA2, "U14"), mgrA).andExpect(status().isConflict());
		api.patchJson("/api/v1/rosters/" + second + "/reject", "{}", idcaAdmin).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("REJECTED"));
		api.patchJson("/api/v1/rosters/" + second + "/approve", "{}", idcaAdmin).andExpect(status().isConflict());
		api.postJson("/api/v1/rosters/submit", roster(player, clubA, "CLUB", seasonA2, "U14"), mgrA).andExpect(status().isCreated());
	}
}
