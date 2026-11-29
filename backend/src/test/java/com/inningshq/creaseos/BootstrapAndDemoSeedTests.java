package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.security.MembershipStatus;
import com.inningshq.creaseos.security.OrgMembershipRepository;
import com.inningshq.creaseos.security.Role;
import com.inningshq.creaseos.support.ApiTestSupport;
import com.inningshq.creaseos.tournament.KycPolicy;
import com.inningshq.creaseos.tournament.TournamentRepositories.TournamentRepository;
import com.inningshq.creaseos.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Runs with the dev profile and a bootstrap admin: the first-start paths. Data is committed (the seeder runs at startup). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "dev"})
class BootstrapAndDemoSeedTests {

	static final String ADMIN_PHONE = ApiTestSupport.randomPhone();

	@DynamicPropertySource
	static void props(DynamicPropertyRegistry r) {
		r.add("app.bootstrap.admin-phone", () -> ADMIN_PHONE);
		r.add("app.bootstrap.admin-password", () -> ApiTestSupport.PASSWORD);
		r.add("app.bootstrap.root-org-code", () -> "mpca");
	}

	@Autowired
	MockMvc mvc;
	@Autowired
	OrgRepository orgs;
	@Autowired
	UserRepository users;
	@Autowired
	OrgMembershipRepository memberships;
	@Autowired
	TournamentRepository tournaments;

	@Test
	void bootstrapAdminCanCreateTopLevelOrgsAndTheDemoPyramidExists() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		var admin = users.findByPhone(ADMIN_PHONE).orElseThrow();
		assertThat(memberships.findByUserIdAndRoleAndStatus(admin.getId(), Role.SUPER_ADMIN, MembershipStatus.ACTIVE)).hasSize(1);
		String login = "{\"identifier\":\"" + ADMIN_PHONE + "\",\"password\":\"" + ApiTestSupport.PASSWORD + "\"}";
		String body = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/auth/login")
				.contentType("application/json").content(login)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		var token = new ApiTestSupport.TestUser(admin.getId(), ADMIN_PHONE, com.jayway.jsonpath.JsonPath.read(body, "$.data.accessToken"));
		String code = ApiTestSupport.unique("boot").toLowerCase();
		api.postJson("/api/v1/orgs", "{\"code\":\"" + code + "\",\"name\":\"Another State\",\"orgType\":\"STATE\",\"city\":\"Bhopal\"}", token)
				.andExpect(status().isCreated());
		var nobody = api.registerAndLogin("Nobody");
		api.postJson("/api/v1/orgs", "{\"code\":\"" + code + "_2\",\"name\":\"Nope\",\"orgType\":\"STATE\",\"city\":\"Bhopal\"}", nobody)
				.andExpect(status().isForbidden());

		// demo pyramid: IDCA under MPCA, two clubs and two schools, two tournaments with the two KYC policies
		var idca = orgs.findByCode("idca").orElseThrow();
		assertThat(orgs.findByCode("mpca").orElseThrow().getId()).isEqualTo(idca.getParentOrgId());
		for (String c : new String[] {"indore_cc", "holkar_cc", "dps_indore", "st_paul_indore"}) {
			assertThat(orgs.findByCode(c).orElseThrow().getParentOrgId()).isEqualTo(idca.getId());
		}
		var all = tournaments.findAll();
		assertThat(all.stream().filter(t -> "Inter-School U12 15-over Cup".equals(t.getName())).findFirst().orElseThrow().getKycPolicy())
				.isEqualTo(KycPolicy.BASIC_SCHOOL_ID);
		assertThat(all.stream().filter(t -> "IDCA Club T20 League".equals(t.getName())).findFirst().orElseThrow().getKycPolicy())
				.isEqualTo(KycPolicy.STRICT_ASSOCIATION_KYC);
		for (String phone : new String[] {"+919000000002", "+919000000003", "+919000000004", "+919000000005", "+919000000006"}) {
			assertThat(users.findByPhone(phone)).isPresent();
		}
	}
}
