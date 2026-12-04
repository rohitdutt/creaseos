package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import java.time.Duration;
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
class PlayerKycDocumentsTests {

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

	static String playerJson(UUID orgId, String aadhaar) {
		return "{\"orgId\":\"" + orgId + "\",\"fullName\":\"Aarav Sharma\",\"phone\":\"" + ApiTestSupport.randomPhone()
				+ "\",\"dateOfBirth\":\"2015-03-10\",\"gender\":\"MALE\",\"battingStyle\":\"RIGHT_HAND\""
				+ (aadhaar == null ? "" : ",\"aadhaar\":\"" + aadhaar + "\"") + "}";
	}

	static String presignJson(String docType) {
		return "{\"docType\":\"" + docType + "\",\"mimeType\":\"image/jpeg\",\"fileSizeBytes\":2048,\"sha256\":\""
				+ "a".repeat(64) + "\"}";
	}

	@Test
	void documentsKycAndQrFollowTheOrganizationScope() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("k");
		UUID idca = org("idca_" + s, OrgType.DIVISION, null);
		UUID club = org("club_a_" + s, OrgType.CLUB, idca);
		UUID sx = org("school_x_" + s, OrgType.SCHOOL, idca);
		UUID sy = org("school_y_" + s, OrgType.SCHOOL, idca);
		TestUser idcaAdmin = api.registerAndLogin("IDCA Admin");
		TestUser coordX = api.registerAndLogin("Coordinator X");
		TestUser coordY = api.registerAndLogin("Coordinator Y");
		TestUser mgrA = api.registerAndLogin("Manager A");
		TestUser stranger = api.registerAndLogin("Stranger");
		grant(idcaAdmin, idca, Role.ORG_ADMIN);
		grant(coordX, sx, Role.SCHOOL_COORDINATOR);
		grant(coordY, sy, Role.SCHOOL_COORDINATOR);
		grant(mgrA, club, Role.CLUB_MANAGER);

		// registration: only the school's own coordinator (or an admin above it)
		String aadhaar = ApiTestSupport.randomAadhaar();
		api.postJson("/api/v1/players", playerJson(sx, aadhaar), coordY).andExpect(status().isForbidden());
		var created = api.postJson("/api/v1/players", playerJson(sx, aadhaar), coordX).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.kycStatus").value("PENDING"))
				.andExpect(jsonPath("$.data.aadhaarLast4").value(aadhaar.substring(8)))
				.andExpect(jsonPath("$.data.playerCode").value(org.hamcrest.Matchers.matchesPattern("MP-\\d{4}-\\d{6}")))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(aadhaar))));
		String playerId = ApiTestSupport.read(created, "$.data.id");
		String qr = ApiTestSupport.read(created, "$.data.qrToken");
		// the same Aadhaar cannot be registered twice, anywhere
		api.postJson("/api/v1/players", playerJson(club, aadhaar), mgrA).andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.code").value("DUPLICATE_PLAYER"));

		// the org's player list powers the admin pickers: scoped to the org, filterable by name or code
		String code = ApiTestSupport.read(api.get("/api/v1/players/" + playerId, coordX).andExpect(status().isOk()), "$.data.playerCode");
		api.get("/api/v1/players?orgId=" + sx, coordX).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].id").value(playerId))
				.andExpect(jsonPath("$.data[0].playerCode").value(code))
				.andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("phone"))));
		api.get("/api/v1/players?orgId=" + sx + "&q=" + code.toLowerCase(), idcaAdmin).andExpect(jsonPath("$.data.length()").value(1));
		api.get("/api/v1/players?orgId=" + sx + "&q=zzzz-nobody", coordX).andExpect(jsonPath("$.data.length()").value(0));
		api.get("/api/v1/players?orgId=" + sx, coordY).andExpect(status().isForbidden());
		api.get("/api/v1/players?orgId=" + club, coordX).andExpect(status().isForbidden());

		// upload: file type and size are checked, scope applies
		api.postJson("/api/v1/players/" + playerId + "/documents/presign-upload", presignJson("SCHOOL_ID_CARD"), coordY)
				.andExpect(status().isForbidden());
		api.postJson("/api/v1/players/" + playerId + "/documents/presign-upload",
				presignJson("SCHOOL_ID_CARD").replace("image/jpeg", "text/html"), coordX).andExpect(status().isUnprocessableEntity());
		api.postJson("/api/v1/players/" + playerId + "/documents/presign-upload",
				presignJson("SCHOOL_ID_CARD").replace("2048", "999999999"), coordX).andExpect(status().isUnprocessableEntity());
		var up = api.postJson("/api/v1/players/" + playerId + "/documents/presign-upload", presignJson("SCHOOL_ID_CARD"), coordX)
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.expiresInSeconds").value(900))
				.andExpect(jsonPath("$.data.method").value("PUT"));
		String docId = ApiTestSupport.read(up, "$.data.documentId");

		// viewing a KYC document: 403 for another school, a club and strangers; 200 for own school and the division admin
		String view = "/api/v1/players/" + playerId + "/documents/" + docId + "/presign-view";
		api.get(view, coordY).andExpect(status().isForbidden());
		api.get(view, mgrA).andExpect(status().isForbidden());
		api.get(view, stranger).andExpect(status().isForbidden());
		api.get(view, coordX).andExpect(status().isOk());
		api.get(view, idcaAdmin).andExpect(status().isOk()).andExpect(jsonPath("$.data.expiresInSeconds").value(900));
		assertThat(storage.lastTtl).isEqualTo(Duration.ofMinutes(15));
		api.get("/api/v1/players/" + playerId, coordY).andExpect(status().isForbidden());
		api.get("/api/v1/players/" + playerId, coordX).andExpect(status().isOk());

		// KYC: basic needs a file that is really in storage; strict is admin-only and needs Aadhaar proof
		String kyc = "/api/v1/players/" + playerId + "/kyc";
		api.patchJson(kyc, "{\"action\":\"APPROVE_BASIC\"}", coordX).andExpect(status().isUnprocessableEntity())
				.andExpect(jsonPath("$.error.code").value("KYC_REQUIREMENTS_NOT_MET"));
		storage.markAllPresignedUploaded();
		api.patchJson(kyc, "{\"action\":\"APPROVE_BASIC\"}", coordY).andExpect(status().isForbidden());
		api.patchJson(kyc, "{\"action\":\"APPROVE_BASIC\"}", coordX).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.kycStatus").value("BASIC_VERIFIED"));
		api.patchJson(kyc, "{\"action\":\"APPROVE_STRICT\"}", coordX).andExpect(status().isForbidden());
		api.patchJson(kyc, "{\"action\":\"APPROVE_STRICT\"}", idcaAdmin).andExpect(status().isUnprocessableEntity());
		api.postJson("/api/v1/players/" + playerId + "/documents/presign-upload", presignJson("AADHAAR"), idcaAdmin)
				.andExpect(status().isOk());
		storage.markAllPresignedUploaded();
		api.patchJson(kyc, "{\"action\":\"APPROVE_STRICT\"}", idcaAdmin).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.kycStatus").value("VERIFIED"));
		api.patchJson(kyc, "{\"action\":\"REJECT\"}", idcaAdmin).andExpect(status().isUnprocessableEntity());
		api.patchJson(kyc, "{\"action\":\"REJECT\",\"reason\":\"Photo does not match\"}", idcaAdmin)
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.kycStatus").value("REJECTED"))
				.andExpect(jsonPath("$.data.kycRejectionReason").value("Photo does not match"));

		// QR check at the ground: members whose scope covers the player see a minimal record, others get 403
		api.get("/api/v1/players/qr/" + qr, idcaAdmin).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.fullName").value("Aarav Sharma"))
				.andExpect(jsonPath("$.data.dateOfBirth").doesNotExist());
		api.get("/api/v1/players/qr/" + qr, stranger).andExpect(status().isForbidden());

		// MPCA above IDCA: its super admin gains access to the document immediately after IDCA is moved under it
		UUID mpca = org("mpca_" + s, OrgType.STATE, null);
		TestUser mpcaSuper = api.registerAndLogin("MPCA Super Admin");
		grant(mpcaSuper, mpca, Role.SUPER_ADMIN);
		api.get(view, mpcaSuper).andExpect(status().isForbidden());
		TestUser federation = api.registerAndLogin("Federation Admin");
		grant(federation, idca, Role.ORG_ADMIN);
		grant(federation, mpca, Role.ORG_ADMIN);
		api.patchJson("/api/v1/orgs/" + idca + "/reparent", "{\"newParentId\":\"" + mpca + "\"}", federation)
				.andExpect(status().isOk());
		api.get(view, mpcaSuper).andExpect(status().isOk());
		api.get(view, coordY).andExpect(status().isForbidden());
	}
}
