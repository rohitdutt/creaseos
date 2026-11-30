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
import com.inningshq.creaseos.support.FakeObjectStorage;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * One player, three competitions in one season: an inter-school event (basic KYC), an IDCA club event (strict KYC)
 * and an MPCA inter-divisional event (strict KYC), each via a different roster tier.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class TournamentSquadPolicyTests {

	@Autowired
	MockMvc mvc;
	@Autowired
	OrgService orgService;
	@Autowired
	OrgMembershipRepository memberships;
	@Autowired
	FakeObjectStorage storage;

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

	String season(ApiTestSupport api, UUID orgId, TestUser admin) throws Exception {
		String body = "{\"name\":\"2026-27\",\"startDate\":\"2026-04-01\",\"endDate\":\"2027-03-31\",\"ageCutoffDate\":\"2026-09-01\",\"active\":true}";
		return ApiTestSupport.read(api.postJson("/api/v1/orgs/" + orgId + "/seasons", body, admin).andExpect(status().isCreated()), "$.data.id");
	}

	static String roster(String player, UUID org, String tier, String season) {
		return "{\"playerId\":\"" + player + "\",\"memberOrgId\":\"" + org + "\",\"affiliationTier\":\"" + tier
				+ "\",\"seasonId\":\"" + season + "\",\"ageGroup\":\"U12\"}";
	}

	static String tournament(UUID host, String season, String name, String level, String format, String extra) {
		return "{\"hostOrgId\":\"" + host + "\",\"seasonId\":\"" + season + "\",\"name\":\"" + name
				+ "\",\"competitionLevel\":\"" + level + "\",\"ageGroup\":\"U12\",\"format\":\"" + format + "\"" + extra + "}";
	}

	String roster(ApiTestSupport api, String player, UUID org, String tier, String season, TestUser submitter,
			TestUser approver) throws Exception {
		String id = ApiTestSupport.read(api.postJson("/api/v1/rosters/submit", roster(player, org, tier, season), submitter)
				.andExpect(status().isCreated()), "$.data.id");
		api.patchJson("/api/v1/rosters/" + id + "/approve", "{}", approver).andExpect(status().isOk());
		return id;
	}

	@Test
	void kycPolicyRosterAndAgeRulesGateSquadEntry() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("q");
		UUID mpca = org("mpca_" + s, OrgType.STATE, null);
		UUID idca = org("idca_" + s, OrgType.DIVISION, mpca);
		UUID clubA = org("club_a_" + s, OrgType.CLUB, idca);
		UUID clubB = org("club_b_" + s, OrgType.CLUB, idca);
		UUID sx = org("school_x_" + s, OrgType.SCHOOL, idca);
		TestUser mpcaAdmin = api.registerAndLogin("MPCA Admin");
		TestUser idcaAdmin = api.registerAndLogin("IDCA Admin");
		TestUser coordX = api.registerAndLogin("Coordinator X");
		TestUser mgrA = api.registerAndLogin("Manager A");
		TestUser mgrB = api.registerAndLogin("Manager B");
		TestUser selector = api.registerAndLogin("Selector");
		grant(mpcaAdmin, mpca, Role.ORG_ADMIN);
		grant(idcaAdmin, idca, Role.ORG_ADMIN);
		grant(coordX, sx, Role.SCHOOL_COORDINATOR);
		grant(mgrA, clubA, Role.CLUB_MANAGER);
		grant(mgrB, clubB, Role.CLUB_MANAGER);
		grant(selector, idca, Role.SELECTOR);
		String seasonSx = season(api, sx, mpcaAdmin);
		String seasonA = season(api, clubA, mpcaAdmin);
		String seasonB = season(api, clubB, mpcaAdmin);
		String seasonIdca = season(api, idca, mpcaAdmin);
		String seasonMpca = season(api, mpca, mpcaAdmin);

		// one player registered by the school, basic-verified by the school
		String aadhaar = ApiTestSupport.randomAadhaar();
		String player = ApiTestSupport.read(api.postJson("/api/v1/players", "{\"orgId\":\"" + sx
				+ "\",\"fullName\":\"Aarav Sharma\",\"phone\":\"" + ApiTestSupport.randomPhone()
				+ "\",\"dateOfBirth\":\"2015-03-10\",\"gender\":\"MALE\",\"aadhaar\":\"" + aadhaar + "\"}", coordX)
				.andExpect(status().isCreated()), "$.data.id");
		String docs = "/api/v1/players/" + player + "/documents/presign-upload";
		String sha = "b".repeat(64);
		api.postJson(docs, "{\"docType\":\"SCHOOL_ID_CARD\",\"mimeType\":\"image/png\",\"fileSizeBytes\":900,\"sha256\":\"" + sha + "\"}", coordX)
				.andExpect(status().isOk());
		api.postJson(docs, "{\"docType\":\"AADHAAR\",\"mimeType\":\"application/pdf\",\"fileSizeBytes\":900,\"sha256\":\"" + sha + "\"}", coordX)
				.andExpect(status().isOk());
		storage.markAllPresignedUploaded();
		api.patchJson("/api/v1/players/" + player + "/kyc", "{\"action\":\"APPROVE_BASIC\"}", coordX).andExpect(status().isOk());

		roster(api, player, sx, "SCHOOL", seasonSx, coordX, coordX);
		roster(api, player, clubA, "CLUB", seasonA, mgrA, idcaAdmin);
		roster(api, player, idca, "DIVISION_REP", seasonIdca, selector, idcaAdmin);

		// 1. inter-school U12, 15 overs, basic school ID is enough
		String t1 = ApiTestSupport.read(api.postJson("/api/v1/tournaments", tournament(sx, seasonSx, "Inter-School U12",
				"INTER_SCHOOL", "CUSTOM_OVERS", ",\"oversPerInnings\":15,\"kycPolicy\":\"BASIC_SCHOOL_ID\""), coordX)
				.andExpect(status().isCreated()).andExpect(jsonPath("$.data.oversPerInnings").value(15))
				.andExpect(jsonPath("$.data.kycPolicy").value("BASIC_SCHOOL_ID"))
				.andExpect(jsonPath("$.data.squadRules.max_squad_size").value(16)), "$.data.id");
		String team1 = ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t1 + "/teams",
				"{\"representingOrgId\":\"" + sx + "\",\"teamName\":\"X Juniors\"}", coordX).andExpect(status().isCreated()), "$.data.id");
		String squad1 = "/api/v1/tournaments/" + t1 + "/teams/" + team1 + "/squad";
		api.postJson(squad1, "{\"playerId\":\"" + player + "\"}", mgrA).andExpect(status().isForbidden());
		// a typed id that is not a UUID is a clear 400 naming the field, not a vague "malformed body"
		api.postJson(squad1, "{\"playerId\":\"test21\",\"captain\":true,\"wicketKeeper\":true}", coordX)
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("playerId: 'test21' is not a valid UUID")));
		api.postJson(squad1, "{\"captain\":true}", coordX).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
		api.postJson(squad1, "{\"playerId\":\"" + player + "\",\"playerCode\":\"MP-2026-000001\"}", coordX)
				.andExpect(status().isBadRequest());
		api.postJson(squad1, "{\"playerCode\":\"NOPE-1\"}", coordX).andExpect(status().isNotFound());
		// the player can be picked by their human-readable code (case-insensitive), as the admin form does
		String code = ApiTestSupport.read(api.get("/api/v1/players/" + player, coordX).andExpect(status().isOk()), "$.data.playerCode");
		api.postJson(squad1, "{\"playerCode\":\" " + code.toLowerCase() + " \",\"captain\":true,\"wicketKeeper\":true}", coordX)
				.andExpect(status().isCreated()).andExpect(jsonPath("$.data.playerId").value(player))
				.andExpect(jsonPath("$.data.captain").value(true)).andExpect(jsonPath("$.data.wicketKeeper").value(true));
		api.postJson(squad1, "{\"playerId\":\"" + player + "\"}", coordX).andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.code").value("PLAYER_ALREADY_IN_TOURNAMENT"));

		// 2. IDCA club T20: strict KYC is mandatory, so the same basic-verified player is refused with 422
		api.postJson("/api/v1/tournaments", tournament(idca, seasonIdca, "IDCA Club T20", "INTER_CLUB", "T20",
				",\"kycPolicy\":\"NONE\""), idcaAdmin).andExpect(status().isUnprocessableEntity())
				.andExpect(jsonPath("$.error.code").value("INVALID_KYC_POLICY"));
		api.postJson("/api/v1/tournaments", tournament(idca, seasonIdca, "IDCA Club T20", "INTER_CLUB", "T20", ""), coordX)
				.andExpect(status().isForbidden());
		String t2 = ApiTestSupport.read(api.postJson("/api/v1/tournaments", tournament(idca, seasonIdca, "IDCA Club T20",
				"INTER_CLUB", "T20", ""), idcaAdmin).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.kycPolicy").value("STRICT_ASSOCIATION_KYC"))
				.andExpect(jsonPath("$.data.oversPerInnings").value(20)), "$.data.id");
		api.patchJson("/api/v1/tournaments/" + t2 + "/status", "{\"status\":\"REGISTRATION_OPEN\"}", idcaAdmin).andExpect(status().isOk());
		String teamA = ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t2 + "/teams",
				"{\"representingOrgId\":\"" + clubA + "\",\"teamName\":\"Club A XI\"}", mgrA).andExpect(status().isCreated()), "$.data.id");
		api.postJson("/api/v1/tournaments/" + t2 + "/teams", "{\"representingOrgId\":\"" + clubA + "\",\"teamName\":\"Impostor XI\"}", mgrB)
				.andExpect(status().isForbidden());
		api.postJson("/api/v1/tournaments/" + t2 + "/teams", "{\"representingOrgId\":\"" + sx + "\",\"teamName\":\"School in club event\"}", coordX)
				.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("TEAM_ORG_NOT_ALLOWED"));
		String squad2 = "/api/v1/tournaments/" + t2 + "/teams/" + teamA + "/squad";
		api.postJson(squad2, "{\"playerId\":\"" + player + "\"}", mgrA).andExpect(status().isUnprocessableEntity())
				.andExpect(jsonPath("$.error.code").value("KYC_POLICY_VIOLATION"));
		api.patchJson("/api/v1/players/" + player + "/kyc", "{\"action\":\"APPROVE_STRICT\"}", idcaAdmin).andExpect(status().isOk());
		api.postJson(squad2, "{\"playerId\":\"" + player + "\",\"wicketKeeper\":true}", mgrA).andExpect(status().isCreated());
		// a club that never rostered the player cannot field them
		String teamB = ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t2 + "/teams",
				"{\"representingOrgId\":\"" + clubB + "\",\"teamName\":\"Club B XI\"}", mgrB).andExpect(status().isCreated()), "$.data.id");
		api.postJson("/api/v1/tournaments/" + t2 + "/teams/" + teamB + "/squad", "{\"playerId\":\"" + player + "\"}", mgrB)
				.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("NOT_ROSTERED"));
		api.get(squad2, mgrA).andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1));
		api.get(squad2, coordX).andExpect(status().isForbidden());

		// 3. MPCA inter-divisional: the Indore Division squad, selected via the DIVISION_REP roster
		String t3 = ApiTestSupport.read(api.postJson("/api/v1/tournaments", tournament(mpca, seasonMpca, "MPCA Inter-Divisional U12",
				"INTER_DIVISIONAL", "MULTI_DAY_2", ""), mpcaAdmin).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.oversPerInnings").doesNotExist()), "$.data.id");
		api.postJson("/api/v1/tournaments/" + t3 + "/teams", "{\"representingOrgId\":\"" + clubA + "\",\"teamName\":\"Club in divisional\"}", mpcaAdmin)
				.andExpect(status().isUnprocessableEntity());
		String teamIdca = ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t3 + "/teams",
				"{\"representingOrgId\":\"" + idca + "\",\"teamName\":\"Indore Division\"}", mpcaAdmin).andExpect(status().isCreated()), "$.data.id");
		api.postJson("/api/v1/tournaments/" + t3 + "/teams/" + teamIdca + "/squad", "{\"playerId\":\"" + player + "\"}", coordX)
				.andExpect(status().isForbidden());
		api.postJson("/api/v1/tournaments/" + t3 + "/teams/" + teamIdca + "/squad", "{\"playerId\":\"" + player + "\"}", idcaAdmin)
				.andExpect(status().isCreated());

		// squads are locked once play starts
		api.patchJson("/api/v1/tournaments/" + t1 + "/status", "{\"status\":\"ONGOING\"}", coordX).andExpect(status().isOk());
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.delete("/api/v1/tournaments/" + t1 + "/teams/" + team1 + "/squad/" + player).header("Authorization", "Bearer " + coordX.token()))
				.andExpect(status().isConflict());
	}
}
