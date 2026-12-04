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

/** The reads behind the onboarding screens: player lists, draft tournaments, team and squad names. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class OnboardingReadApiTests {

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

	@Test
	void organisersCanReadWhatTheyAreSettingUpAndOutsidersCannot() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("o");
		UUID state = org("state_" + s, OrgType.STATE, null);
		UUID school = org("school_" + s, OrgType.SCHOOL, state);
		TestUser admin = api.registerAndLogin("State Admin");
		TestUser coord = api.registerAndLogin("Coordinator");
		TestUser outsider = api.registerAndLogin("Outsider");
		grant(admin, state, Role.ORG_ADMIN);
		grant(coord, school, Role.SCHOOL_COORDINATOR);

		String season = ApiTestSupport.read(api.postJson("/api/v1/orgs/" + state + "/seasons",
				"{\"name\":\"2026-27\",\"startDate\":\"2026-04-01\",\"endDate\":\"2027-03-31\",\"ageCutoffDate\":\"2026-09-01\"}", admin)
				.andExpect(status().isCreated()), "$.data.id");
		// the school has no season of its own but may use its parent's
		api.get("/api/v1/orgs/" + school + "/seasons", coord).andExpect(jsonPath("$.data.length()").value(0));
		api.get("/api/v1/orgs/" + school + "/seasons?includeParents=true", coord).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].id").value(season));

		String player = ApiTestSupport.read(api.postJson("/api/v1/players", "{\"orgId\":\"" + school
				+ "\",\"fullName\":\"Aarav Sharma\",\"phone\":\"" + ApiTestSupport.randomPhone()
				+ "\",\"dateOfBirth\":\"2015-03-10\",\"gender\":\"MALE\"}", coord).andExpect(status().isCreated()), "$.data.id");
		api.get("/api/v1/players?orgId=" + school, coord).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].fullName").value("Aarav Sharma"))
				.andExpect(jsonPath("$.data[0].phone").doesNotExist());
		api.get("/api/v1/players?orgId=" + state + "&q=aarav", admin).andExpect(jsonPath("$.data.length()").value(1));
		api.get("/api/v1/players?orgId=" + school + "&q=nobody", coord).andExpect(jsonPath("$.data.length()").value(0));
		api.get("/api/v1/players?orgId=" + school, outsider).andExpect(status().isForbidden());

		api.postJson("/api/v1/rosters/submit", "{\"playerId\":\"" + player + "\",\"memberOrgId\":\"" + school
				+ "\",\"affiliationTier\":\"SCHOOL\",\"seasonId\":\"" + season + "\",\"ageGroup\":\"U12\"}", coord)
				.andExpect(status().isCreated()).andExpect(jsonPath("$.data.playerName").value("Aarav Sharma"));
		String roster = ApiTestSupport.read(api.get("/api/v1/rosters?orgId=" + school, coord)
				.andExpect(jsonPath("$.data[0].playerName").value("Aarav Sharma")), "$.data[0].id");
		api.patchJson("/api/v1/rosters/" + roster + "/approve", "{}", coord).andExpect(status().isOk());

		String t = ApiTestSupport.read(api.postJson("/api/v1/tournaments", "{\"hostOrgId\":\"" + school
				+ "\",\"seasonId\":\"" + season + "\",\"name\":\"Draft Cup\",\"competitionLevel\":\"SCHOOL\","
				+ "\"ageGroup\":\"U12\",\"format\":\"T20\",\"kycPolicy\":\"NONE\"}", coord).andExpect(status().isCreated()), "$.data.id");
		api.get("/api/v1/tournaments?orgId=" + state, admin).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].name").value("Draft Cup"));
		api.get("/api/v1/tournaments/" + t, coord).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("DRAFT"));
		api.get("/api/v1/tournaments/" + t, outsider).andExpect(status().isForbidden());
		api.get("/api/v1/tournaments?orgId=" + school, outsider).andExpect(status().isForbidden());

		String team = ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t + "/teams",
				"{\"representingOrgId\":\"" + school + "\",\"teamName\":\"Juniors\"}", coord).andExpect(status().isCreated()), "$.data.id");
		api.postJson("/api/v1/tournaments/" + t + "/teams/" + team + "/squad", "{\"playerId\":\"" + player + "\"}", coord)
				.andExpect(status().isCreated()).andExpect(jsonPath("$.data.playerName").value("Aarav Sharma"));
		api.get("/api/v1/tournaments/" + t + "/teams", coord).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].squadSize").value(1))
				.andExpect(jsonPath("$.data[0].representingOrgName").value("school_" + s));
		api.get("/api/v1/tournaments/" + t + "/teams/" + team + "/squad", coord)
				.andExpect(jsonPath("$.data[0].playerCode").isNotEmpty())
				.andExpect(jsonPath("$.data[0].kycStatus").value("PENDING"));
		api.get("/api/v1/tournaments/" + t + "/teams", outsider).andExpect(status().isForbidden());
		api.get("/api/v1/tournaments/" + t + "/fixtures", coord).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(0));
		api.get("/api/v1/tournaments/" + t + "/fixtures", outsider).andExpect(status().isForbidden());
	}
}
