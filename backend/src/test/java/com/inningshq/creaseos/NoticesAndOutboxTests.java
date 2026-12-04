package com.inningshq.creaseos;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

import com.inningshq.creaseos.org.OrgDtos.CreateOrgRequest;
import com.inningshq.creaseos.org.OrgService;
import com.inningshq.creaseos.org.OrgType;
import com.inningshq.creaseos.scoring.ScoringRepositories.BallEventRepository;
import com.inningshq.creaseos.scoring.ScoringRepositories.OutboxRepository;
import com.inningshq.creaseos.security.OrgMembership;
import com.inningshq.creaseos.security.OrgMembershipRepository;
import com.inningshq.creaseos.security.Role;
import com.inningshq.creaseos.support.ApiTestSupport;
import com.inningshq.creaseos.support.ApiTestSupport.TestUser;
import com.inningshq.creaseos.tournament.SquadPlayer;
import com.inningshq.creaseos.tournament.SquadPlayerId;
import com.inningshq.creaseos.tournament.TournamentRepositories.SquadRepository;
import com.inningshq.creaseos.outbox.NotificationSender;
import com.inningshq.creaseos.outbox.OutboxProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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
class NoticesAndOutboxTests {

	@Autowired
	com.inningshq.creaseos.security.PlatformAdmins platformAdmins;
	@Autowired
	MockMvc mvc;
	@Autowired
	OrgService orgService;
	@Autowired
	OrgMembershipRepository memberships;
	@Autowired
	SquadRepository squads;
	@Autowired
	BallEventRepository events;
	@Autowired
	OutboxRepository outbox;
	@Autowired
	OutboxProcessor processor;
	@MockitoBean
	NotificationSender sender;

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

	List<String> squad(ApiTestSupport api, UUID club, TestUser admin, String teamId, String tag) throws Exception {
		List<String> ids = new ArrayList<>();
		for (int i = 0; i < 11; i++) {
			String id = ApiTestSupport.read(api.postJson("/api/v1/players", "{\"orgId\":\"" + club + "\",\"fullName\":\"" + tag
					+ " Player " + i + "\",\"phone\":\"" + ApiTestSupport.randomPhone()
					+ "\",\"dateOfBirth\":\"2000-03-10\",\"gender\":\"MALE\",\"aadhaar\":\"" + ApiTestSupport.randomAadhaar() + "\"}", admin)
					.andExpect(status().isCreated()), "$.data.id");
			SquadPlayer sp = new SquadPlayer();
			sp.setId(new SquadPlayerId(UUID.fromString(teamId), UUID.fromString(id)));
			sp.setCaptain(i == 0);
			squads.saveAndFlush(sp);
			ids.add(id);
		}
		return ids;
	}

	static String ball(String uuid, String team, String striker, String non, String bowler, int over, int ball, String extra) {
		return "{\"clientEventUuid\":\"" + uuid + "\",\"inningsNo\":1,\"overNo\":" + over + ",\"ballNo\":" + ball
				+ ",\"battingTeamId\":\"" + team + "\",\"strikerId\":\"" + striker + "\",\"nonStrikerId\":\"" + non
				+ "\",\"bowlerId\":\"" + bowler + "\",\"recordedAtClient\":\"2026-12-05T05:00:00Z\"" + extra + "}";
	}

	String notice(String org, String title, String category, String extra) {
		return "{\"orgId\":\"" + org + "\",\"title\":\"" + title + "\",\"body\":\"Body text\",\"category\":\"" + category + "\"" + extra + "}";
	}

	@Test
	void noticesReachDownTheTreeAndExportAsSafeIcs() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("n");
		UUID mpca = org("mpca_" + s, OrgType.STATE, null);
		UUID idca = org("idca_" + s, OrgType.DIVISION, mpca);
		UUID clubA = org("club_a_" + s, OrgType.CLUB, idca);
		TestUser mpcaAdmin = api.registerAndLogin("MPCA Admin");
		TestUser mgrA = api.registerAndLogin("Manager A");
		TestUser nobody = api.registerAndLogin("Nobody");
		grant(mpcaAdmin, mpca, Role.ORG_ADMIN);
		grant(mgrA, clubA, Role.CLUB_MANAGER);

		api.postJson("/api/v1/notices", notice(mpca.toString(), "x", "NEWS", ""), nobody).andExpect(status().isForbidden());
		api.postJson("/api/v1/notices", notice(mpca.toString(), "x", "NEWS", ""), mgrA).andExpect(status().isForbidden());
		api.postJson("/api/v1/notices", notice(mpca.toString(), "x", "NEWS", ",\"eventEnd\":\"2026-12-10T10:00:00Z\""), mpcaAdmin)
				.andExpect(status().isUnprocessableEntity());
		api.postJson("/api/v1/notices", notice(mpca.toString(), "x", "NEWS", ",\"eventStart\":\"2026-12-10T10:00:00Z\",\"eventEnd\":\"2026-12-10T09:00:00Z\""), mpcaAdmin)
				.andExpect(status().isUnprocessableEntity());

		String circular = ApiTestSupport.read(api.postJson("/api/v1/notices", notice(mpca.toString(), "State circular", "CIRCULAR", ""), mpcaAdmin)
				.andExpect(status().isCreated()), "$.data.id");
		// a title with a comma, semicolon, accents and an attempt to inject a calendar line
		String trial = "Trials, U14; Indore \u00e9\u00e9\u00e9 ".repeat(8) + "\\r\\nEND:VEVENT";
		api.postJson("/api/v1/notices", notice(clubA.toString(), trial, "TRIAL",
				",\"targetAgeGroup\":\"U14\",\"eventStart\":\"2026-12-10T04:30:00Z\",\"eventEnd\":\"2026-12-10T07:30:00Z\""), mgrA)
				.andExpect(status().isCreated());

		// an association sees its own and its ancestors' notices; the club's notice shows only when rolling up
		mvc.perform(get("/api/v1/public/notices?orgId=" + idca)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].title").value("State circular"));
		mvc.perform(get("/api/v1/public/notices?orgId=" + idca + "&includeDescendants=true")).andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].category").value("TRIAL")); // roll-up is its own and below, not above
		mvc.perform(get("/api/v1/public/notices?orgId=" + clubA)).andExpect(jsonPath("$.data.length()").value(2));
		mvc.perform(get("/api/v1/public/notices?orgId=" + clubA + "&category=TRIAL")).andExpect(jsonPath("$.data.length()").value(1));
		mvc.perform(get("/api/v1/public/notices?orgId=" + clubA + "&ageGroup=U12")).andExpect(jsonPath("$.data.length()").value(1));
		mvc.perform(get("/api/v1/public/notices?orgId=" + clubA + "&ageGroup=U14")).andExpect(jsonPath("$.data.length()").value(2));
		mvc.perform(get("/api/v1/public/notices?orgId=" + UUID.randomUUID())).andExpect(status().isNotFound());

		// edits are version checked and bump the version (the ICS SEQUENCE)
		String upd = "{\"title\":\"State circular 2\",\"body\":\"Changed\",\"category\":\"CIRCULAR\",\"version\":0}";
		api.get("/api/v1/public/notices?orgId=" + mpca, mpcaAdmin);
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/notices/" + circular)
				.contentType("application/json").content(upd).header("Authorization", "Bearer " + mgrA.token())).andExpect(status().isForbidden());
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/notices/" + circular)
				.contentType("application/json").content(upd).header("Authorization", "Bearer " + mpcaAdmin.token()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1));
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/notices/" + circular)
				.contentType("application/json").content(upd).header("Authorization", "Bearer " + mpcaAdmin.token()))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("STALE_VERSION"));

		var res = mvc.perform(get("/api/v1/public/notices/calendar.ics?orgId=" + clubA)).andExpect(status().isOk())
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentTypeCompatibleWith("text/calendar"))
				.andReturn().getResponse();
		String ics = new String(res.getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8);
		assertThat(ics).startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n").endsWith("END:VCALENDAR\r\n");
		assertThat(ics.split("BEGIN:VEVENT", -1).length - 1).isEqualTo(1); // only the notice with an event window
		assertThat(ics).contains("DTSTART:20261210T043000Z").contains("DTEND:20261210T073000Z").contains("CATEGORIES:TRIAL");
		for (String line : ics.split("\r\n")) {
			assertThat(line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isLessThanOrEqualTo(75);
		}
		String unfolded = ics.replace("\r\n ", "");
		assertThat(unfolded).contains("Trials\\, U14\\; Indore");
		assertThat(unfolded.lines().filter(l -> l.equals("END:VEVENT")).count()).isEqualTo(1); // the injected one stayed text
	}

	@Test
	void outboxDeliversRetriesWithBackoffAndDeadLettersThenRetryWorks() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("o");
		UUID mpca = org("mpca_" + s, OrgType.STATE, null);
		TestUser admin = api.registerAndLogin("MPCA Admin");
		TestUser root = api.registerAndLogin("Platform Admin");
		grant(admin, mpca, Role.ORG_ADMIN);
		grant(root, mpca, Role.SUPER_ADMIN);
		platformAdmins.add(root.id());

		api.postJson("/api/v1/notices", notice(mpca.toString(), "Hello", "NEWS", ""), admin).andExpect(status().isCreated());
		assertThat(outbox.findAll().stream().filter(e -> "NOTICE_PUBLISHED".equals(e.getEventType()) && "PENDING".equals(e.getStatus())).count()).isEqualTo(1);
		assertThat(processor.runOnce()).isGreaterThanOrEqualTo(1);
		org.mockito.Mockito.verify(sender).send(org.mockito.ArgumentMatchers.eq("NOTICE_PUBLISHED"), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString());
		assertThat(outbox.findAll().stream().filter(e -> "NOTICE_PUBLISHED".equals(e.getEventType())).allMatch(e -> "PROCESSED".equals(e.getStatus()))).isTrue();
		assertThat(processor.runOnce()).isZero();

		// a failing consumer: backoff after the first failure, dead letter after the eighth
		org.mockito.Mockito.doThrow(new IllegalStateException("smtp down")).when(sender).send(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString());
		api.postJson("/api/v1/notices", notice(mpca.toString(), "Second", "NEWS", ""), admin).andExpect(status().isCreated());
		processor.runOnce();
		var failing = outbox.findAll().stream().filter(e -> "PENDING".equals(e.getStatus())).findFirst().orElseThrow();
		assertThat(failing.getRetryCount()).isEqualTo(1);
		assertThat(failing.getNextAttemptAt()).isAfter(Instant.now().plusSeconds(20));
		assertThat(processor.runOnce()).isZero(); // not due yet
		for (int i = 0; i < 7; i++) {
			failing.setNextAttemptAt(Instant.now().minusSeconds(1));
			outbox.saveAndFlush(failing);
			processor.runOnce();
		}
		var dead = outbox.findById(failing.getId()).orElseThrow();
		assertThat(dead.getStatus()).isEqualTo("FAILED_DLQ");
		assertThat(dead.getLastError()).contains("smtp down");

		api.get("/api/v1/admin/outbox", admin).andExpect(status().isForbidden());
		api.get("/api/v1/admin/outbox", root).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].status").value("FAILED_DLQ"));
		org.mockito.Mockito.reset(sender);
		api.postJson("/api/v1/admin/outbox/" + dead.getId() + "/retry", "{}", root).andExpect(status().isOk()).andExpect(jsonPath("$.data").value(true));
		processor.runOnce();
		assertThat(outbox.findById(dead.getId()).orElseThrow().getStatus()).isEqualTo("PROCESSED");
	}
}
