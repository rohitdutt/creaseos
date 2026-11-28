package com.inningshq.creaseos;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class TournamentFixturesTests {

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
	void fixturesOfficialsAndPublicHub() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("f");
		UUID idca = org("idca_" + s, OrgType.DIVISION, null);
		UUID clubA = org("club_a_" + s, OrgType.CLUB, idca);
		UUID clubB = org("club_b_" + s, OrgType.CLUB, idca);
		TestUser admin = api.registerAndLogin("IDCA Admin");
		TestUser scorer = api.registerAndLogin("Scorer");
		TestUser nobody = api.registerAndLogin("Nobody");
		grant(admin, idca, Role.ORG_ADMIN);
		grant(scorer, idca, Role.SCORER);
		String season = ApiTestSupport.read(api.postJson("/api/v1/orgs/" + idca + "/seasons",
				"{\"name\":\"2026-27\",\"startDate\":\"2026-04-01\",\"endDate\":\"2027-03-31\",\"ageCutoffDate\":\"2026-09-01\"}", admin)
				.andExpect(status().isCreated()), "$.data.id");
		String venue = ApiTestSupport.read(api.postJson("/api/v1/venues", "{\"ownerOrgId\":\"" + idca
				+ "\",\"name\":\"Holkar Ground\",\"address\":\"Indore\",\"city\":\"Indore\",\"pitchType\":\"TURF\"}", admin)
				.andExpect(status().isCreated()), "$.data.id");
		api.postJson("/api/v1/venues", "{\"ownerOrgId\":\"" + idca + "\",\"name\":\"x\",\"address\":\"x\",\"city\":\"x\"}", nobody)
				.andExpect(status().isForbidden());

		String base = "{\"hostOrgId\":\"" + idca + "\",\"seasonId\":\"" + season + "\",\"name\":\"IDCA League\",\"competitionLevel\":\"INTER_CLUB\",\"ageGroup\":\"SENIOR\"";
		api.postJson("/api/v1/tournaments", base + ",\"format\":\"T20\"}", nobody).andExpect(status().isForbidden());
		api.postJson("/api/v1/tournaments", base + ",\"format\":\"CUSTOM_OVERS\"}", admin).andExpect(status().isUnprocessableEntity());
		api.postJson("/api/v1/tournaments", base + ",\"format\":\"T20\",\"oversPerInnings\":15}", admin).andExpect(status().isUnprocessableEntity());
		api.postJson("/api/v1/tournaments", base + ",\"format\":\"MULTI_DAY_3\",\"oversPerInnings\":90}", admin).andExpect(status().isUnprocessableEntity());
		api.postJson("/api/v1/tournaments", base + ",\"format\":\"T20\",\"squadRules\":{\"players_per_side\":11,\"max_squad_size\":5,\"max_overs_per_bowler\":4,\"enforce_age_cutoff\":true}}", admin)
				.andExpect(status().isUnprocessableEntity());
		String t = ApiTestSupport.read(api.postJson("/api/v1/tournaments", base + ",\"format\":\"T20\"}", admin).andExpect(status().isCreated()), "$.data.id");
		String teamA = ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t + "/teams",
				"{\"representingOrgId\":\"" + clubA + "\",\"teamName\":\"Club A\",\"groupName\":\"A\"}", admin).andExpect(status().isCreated()), "$.data.id");
		String teamB = ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t + "/teams",
				"{\"representingOrgId\":\"" + clubB + "\",\"teamName\":\"Club B\"}", admin).andExpect(status().isCreated()), "$.data.id");
		api.postJson("/api/v1/tournaments/" + t + "/teams", "{\"representingOrgId\":\"" + clubB + "\",\"teamName\":\"Club B\"}", admin)
				.andExpect(status().isConflict());

		// a draft is not public
		mvc.perform(get("/api/v1/public/tournaments/" + t + "/fixtures")).andExpect(status().isNotFound());

		String m1 = "{\"homeTeamId\":\"" + teamA + "\",\"awayTeamId\":\"" + teamB + "\",\"venueId\":\"" + venue
				+ "\",\"scheduledStart\":\"2026-12-05T04:30:00Z\"";
		api.postJson("/api/v1/tournaments/" + t + "/matches", m1.replace(teamB, teamA) + "}", admin).andExpect(status().isUnprocessableEntity());
		api.postJson("/api/v1/tournaments/" + t + "/matches", m1 + ",\"assignedScorerId\":\"" + nobody.id() + "\"}", admin)
				.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("OFFICIAL_ROLE_MISSING"));
		api.postJson("/api/v1/tournaments/" + t + "/matches", m1 + "}", nobody).andExpect(status().isForbidden());
		api.postJson("/api/v1/tournaments/" + t + "/matches", m1 + ",\"assignedScorerId\":\"" + scorer.id() + "\"}", admin)
				.andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("SCHEDULED"));
		api.postJson("/api/v1/tournaments/" + t + "/matches", m1 + "}", admin).andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.code").value("FIXTURE_CLASH"));
		api.postJson("/api/v1/tournaments/" + t + "/matches", m1.replace("2026-12-05", "2026-12-12") + "}", admin).andExpect(status().isCreated());

		// public hub, no login: fixtures show names and venue only
		api.patchJson("/api/v1/tournaments/" + t + "/status", "{\"status\":\"DRAFT\"}", admin).andExpect(status().isConflict());
		api.patchJson("/api/v1/tournaments/" + t + "/status", "{\"status\":\"ONGOING\"}", admin).andExpect(status().isOk());
		mvc.perform(get("/api/v1/public/tournaments/" + t + "/fixtures")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(2)).andExpect(jsonPath("$.data[0].homeTeam").value("Club A"))
				.andExpect(jsonPath("$.data[0].venue").value("Holkar Ground"))
				.andExpect(jsonPath("$.data[0].assignedScorerId").doesNotExist());
		mvc.perform(get("/api/v1/public/tournaments?competitionLevel=INTER_CLUB&orgId=" + idca)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].name").value("IDCA League"));
		mvc.perform(get("/api/v1/public/tournaments?competitionLevel=STATE&orgId=" + idca)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(0));
		mvc.perform(get("/api/v1/public/tournaments?orgId=" + clubA)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(0));
	}
}
