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
class LiveScoringApiTests {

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

	@Test
	void scorerSyncsOfflineBatchesIdempotentlyWithUndoAndPublicReads() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("s");
		UUID idca = org("idca_" + s, OrgType.DIVISION, null);
		UUID clubA = org("club_a_" + s, OrgType.CLUB, idca);
		UUID clubB = org("club_b_" + s, OrgType.CLUB, idca);
		TestUser admin = api.registerAndLogin("IDCA Admin");
		TestUser scorer = api.registerAndLogin("Scorer");
		TestUser other = api.registerAndLogin("Other Scorer");
		grant(admin, idca, Role.ORG_ADMIN);
		grant(scorer, idca, Role.SCORER);
		grant(other, idca, Role.SCORER);
		String season = ApiTestSupport.read(api.postJson("/api/v1/orgs/" + idca + "/seasons",
				"{\"name\":\"2026-27\",\"startDate\":\"2026-04-01\",\"endDate\":\"2027-03-31\",\"ageCutoffDate\":\"2026-09-01\"}", admin)
				.andExpect(status().isCreated()), "$.data.id");
		String t = ApiTestSupport.read(api.postJson("/api/v1/tournaments", "{\"hostOrgId\":\"" + idca + "\",\"seasonId\":\"" + season
				+ "\",\"name\":\"IDCA League\",\"competitionLevel\":\"INTER_CLUB\",\"ageGroup\":\"SENIOR\",\"format\":\"T20\"}", admin)
				.andExpect(status().isCreated()), "$.data.id");
		String teamA = ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t + "/teams",
				"{\"representingOrgId\":\"" + clubA + "\",\"teamName\":\"Club A\"}", admin).andExpect(status().isCreated()), "$.data.id");
		String teamB = ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t + "/teams",
				"{\"representingOrgId\":\"" + clubB + "\",\"teamName\":\"Club B\"}", admin).andExpect(status().isCreated()), "$.data.id");
		List<String> a = squad(api, clubA, admin, teamA, "A");
		List<String> b = squad(api, clubB, admin, teamB, "B");
		String match = ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t + "/matches", "{\"homeTeamId\":\"" + teamA
				+ "\",\"awayTeamId\":\"" + teamB + "\",\"scheduledStart\":\"2026-12-05T04:30:00Z\",\"assignedScorerId\":\""
				+ scorer.id() + "\"}", admin).andExpect(status().isCreated()), "$.data.id");
		String events = "/api/v1/matches/" + match + "/events";
		String card = "/api/v1/public/matches/" + match + "/scorecard";

		// not public while the tournament is a draft
		mvc.perform(get(card)).andExpect(status().isNotFound());
		api.patchJson("/api/v1/tournaments/" + t + "/status", "{\"status\":\"ONGOING\"}", admin).andExpect(status().isOk());
		mvc.perform(get(card)).andExpect(status().isOk()).andExpect(jsonPath("$.data.innings.length()").value(0))
				.andExpect(jsonPath("$.data.status").value("SCHEDULED"));

		String c1 = UUID.randomUUID().toString();
		String c2 = UUID.randomUUID().toString();
		String c3 = UUID.randomUUID().toString();
		String batch = "{\"events\":[" + ball(c1, teamA, a.get(0), a.get(1), b.get(0), 0, 1, ",\"runsOffBat\":4") + ","
				+ ball(c2, teamA, a.get(0), a.get(1), b.get(0), 0, 1, ",\"extraType\":\"WIDE\",\"extraRuns\":1") + ","
				+ ball(c3, teamA, a.get(0), a.get(1), b.get(0), 0, 2, ",\"wicket\":true,\"wicketType\":\"BOWLED\"") + "]}";

		// toss first, and only by the assigned scorer or an administrator
		api.postJson(events, batch, scorer).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("TOSS_REQUIRED"));
		String toss = "{\"winnerTeamId\":\"" + teamA + "\",\"decision\":\"BAT\"}";
		api.postJson("/api/v1/matches/" + match + "/toss", toss, other).andExpect(status().isForbidden());
		api.postJson("/api/v1/matches/" + match + "/toss", "{\"winnerTeamId\":\"" + UUID.randomUUID() + "\",\"decision\":\"BAT\"}", scorer)
				.andExpect(status().isUnprocessableEntity());
		api.postJson("/api/v1/matches/" + match + "/toss", toss, scorer).andExpect(status().isNoContent());
		api.postJson(events, batch, other).andExpect(status().isForbidden());
		api.postJson(events, batch, null).andExpect(status().isUnauthorized());

		// first upload, then the identical retry (flaky network): nothing is duplicated
		api.postJson(events, batch, scorer).andExpect(status().isOk()).andExpect(jsonPath("$.data.accepted").value(3))
				.andExpect(jsonPath("$.data.duplicates").value(0)).andExpect(jsonPath("$.data.lastSeqNo").value(3));
		api.postJson(events, batch, scorer).andExpect(status().isOk()).andExpect(jsonPath("$.data.accepted").value(0))
				.andExpect(jsonPath("$.data.duplicates").value(3)).andExpect(jsonPath("$.data.lastSeqNo").value(3));
		assertThat(this.events.maxSeq(UUID.fromString(match))).isEqualTo(3);
		assertThat(outbox.count()).isEqualTo(1);

		mvc.perform(get(card)).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("LIVE"))
				.andExpect(jsonPath("$.data.innings[0].runs").value(5)).andExpect(jsonPath("$.data.innings[0].wickets").value(1))
				.andExpect(jsonPath("$.data.innings[0].overs").value("0.2"))
				.andExpect(jsonPath("$.data.innings[0].battingTeam").value("Club A"))
				.andExpect(jsonPath("$.data.innings[0].batting[0].name").value("A Player 0"))
				.andExpect(jsonPath("$.data.innings[0].bowling[0].wickets").value(1))
				.andExpect(jsonPath("$.data.lastSeqNo").value(3));

		// undo the boundary: a new event, the original row stays
		String u1 = UUID.randomUUID().toString();
		String undo = "{\"events\":[{\"clientEventUuid\":\"" + u1 + "\",\"eventType\":\"UNDO\",\"targetEventUuid\":\"" + c1
				+ "\",\"inningsNo\":1,\"overNo\":0,\"ballNo\":1,\"recordedAtClient\":\"2026-12-05T05:01:00Z\"}]}";
		api.postJson(events, undo, scorer).andExpect(status().isOk()).andExpect(jsonPath("$.data.lastSeqNo").value(4));
		assertThat(this.events.findByMatchIdOrderBySeqNoAsc(UUID.fromString(match))).hasSize(4);
		mvc.perform(get(card)).andExpect(jsonPath("$.data.innings[0].runs").value(1));

		// undoing it twice, or undoing an undo, or an unknown event, is refused
		String again = undo.replace(u1, UUID.randomUUID().toString());
		api.postJson(events, again, scorer).andExpect(status().isUnprocessableEntity());
		api.postJson(events, undo.replace(u1, UUID.randomUUID().toString()).replace(c1, u1), scorer).andExpect(status().isUnprocessableEntity());
		api.postJson(events, undo.replace(u1, UUID.randomUUID().toString()).replace(c1, UUID.randomUUID().toString()), scorer)
				.andExpect(status().isUnprocessableEntity());

		// an invalid event rejects the whole batch: the valid first ball is not kept
		String good = UUID.randomUUID().toString();
		String bad = "{\"events\":[" + ball(good, teamA, a.get(0), a.get(1), b.get(0), 0, 3, ",\"runsOffBat\":1") + ","
				+ ball(UUID.randomUUID().toString(), teamA, a.get(0), a.get(1), a.get(2), 0, 4, ",\"runsOffBat\":1") + "]}";
		api.postJson(events, bad, scorer).andExpect(status().isUnprocessableEntity())
				.andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.startsWith("events[1]")));
		assertThat(this.events.maxSeq(UUID.fromString(match))).isEqualTo(4);
		api.postJson(events, "{\"events\":[" + ball(UUID.randomUUID().toString(), teamA, a.get(0), a.get(1), b.get(0), 0, 3,
				",\"runsOffBat\":0,\"extraType\":\"WIDE\",\"extraRuns\":1,\"wicket\":true,\"wicketType\":\"BOWLED\"") + "]}", scorer)
				.andExpect(status().isUnprocessableEntity());
		api.postJson(events, "{\"events\":[]}", scorer).andExpect(status().isBadRequest());

		// innings break and match end drive the match status, an administrator may also correct
		String end = "{\"events\":[{\"clientEventUuid\":\"" + UUID.randomUUID() + "\",\"eventType\":\"INNINGS_END\",\"inningsNo\":1,"
				+ "\"overNo\":0,\"ballNo\":0,\"recordedAtClient\":\"2026-12-05T06:00:00Z\"}]}";
		api.postJson(events, end, admin).andExpect(status().isOk());
		mvc.perform(get(card)).andExpect(jsonPath("$.data.status").value("INNINGS_BREAK"));
		mvc.perform(get("/api/v1/public/matches/" + UUID.randomUUID() + "/scorecard")).andExpect(status().isNotFound());
	}
}
