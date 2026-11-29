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
class LockAndStandingsApiTests {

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

	String ev(String team, String bat, String non, String bowl, int ball, int runs, int inn) {
		return "{\"clientEventUuid\":\"" + UUID.randomUUID() + "\",\"inningsNo\":" + inn + ",\"overNo\":0,\"ballNo\":" + ball
				+ ",\"battingTeamId\":\"" + team + "\",\"strikerId\":\"" + bat + "\",\"nonStrikerId\":\"" + non
				+ "\",\"bowlerId\":\"" + bowl + "\",\"runsOffBat\":" + runs + ",\"recordedAtClient\":\"2026-12-05T05:00:00Z\"}";
	}

	@Test
	void lockWritesTheResultAndStandingsFollowFromLockedMatchesOnly() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("l");
		UUID idca = org("idca_" + s, OrgType.DIVISION, null);
		UUID clubA = org("club_a_" + s, OrgType.CLUB, idca);
		UUID clubB = org("club_b_" + s, OrgType.CLUB, idca);
		TestUser admin = api.registerAndLogin("IDCA Admin");
		TestUser scorer = api.registerAndLogin("Scorer");
		TestUser outsider = api.registerAndLogin("Outsider");
		grant(admin, idca, Role.ORG_ADMIN);
		grant(scorer, idca, Role.SCORER);
		String season = ApiTestSupport.read(api.postJson("/api/v1/orgs/" + idca + "/seasons",
				"{\"name\":\"2026-27\",\"startDate\":\"2026-04-01\",\"endDate\":\"2027-03-31\",\"ageCutoffDate\":\"2026-09-01\"}", admin)
				.andExpect(status().isCreated()), "$.data.id");
		String t = ApiTestSupport.read(api.postJson("/api/v1/tournaments", "{\"hostOrgId\":\"" + idca + "\",\"seasonId\":\"" + season
				+ "\",\"name\":\"One Over League\",\"competitionLevel\":\"INTER_CLUB\",\"ageGroup\":\"SENIOR\",\"format\":\"CUSTOM_OVERS\",\"oversPerInnings\":1}", admin)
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
		api.patchJson("/api/v1/tournaments/" + t + "/status", "{\"status\":\"ONGOING\"}", admin).andExpect(status().isOk());
		String standings = "/api/v1/public/tournaments/" + t + "/standings";
		String lock = "/api/v1/matches/" + match + "/lock";

		api.postJson("/api/v1/matches/" + match + "/toss", "{\"winnerTeamId\":\"" + teamA + "\",\"decision\":\"BAT\"}", scorer)
				.andExpect(status().isNoContent());
		// A scores 6 off 6 balls (1 each), B chases with 2 a ball and wins after 4 balls
		StringBuilder evs = new StringBuilder();
		for (int i = 1; i <= 6; i++) {
			evs.append(ev(teamA, a.get(0), a.get(1), b.get(0), i, 1, 1)).append(',');
		}
		for (int i = 1; i <= 4; i++) {
			evs.append(ev(teamB, b.get(0), b.get(1), a.get(2), i, 2, 2)).append(',');
		}
		evs.append("{\"clientEventUuid\":\"" + UUID.randomUUID() + "\",\"eventType\":\"MATCH_END\",\"inningsNo\":2,\"overNo\":0,\"ballNo\":0,\"recordedAtClient\":\"2026-12-05T06:00:00Z\"}");
		api.postJson("/api/v1/matches/" + match + "/events", "{\"events\":[" + evs + "]}", scorer).andExpect(status().isOk());

		// only the assigned referee/admin may lock, and only a completed match
		api.postJson(lock, "{}", outsider).andExpect(status().isForbidden());
		api.postJson(lock, "{}", scorer).andExpect(status().isForbidden());
		mvc.perform(get(standings)).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].played").value(0));

		api.postJson(lock, "{}", admin).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("LOCKED"))
				.andExpect(jsonPath("$.data.resultSummary").value("Club B won by 10 wickets"))
				.andExpect(jsonPath("$.data.pointsHome").value(0.0)).andExpect(jsonPath("$.data.pointsAway").value(2.0));
		api.postJson(lock, "{}", admin).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("ALREADY_LOCKED"));
		// a locked match takes no more scoring
		api.postJson("/api/v1/matches/" + match + "/events", "{\"events\":[" + ev(teamA, a.get(0), a.get(1), b.get(0), 1, 1, 3) + "]}", scorer)
				.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("MATCH_CLOSED"));

		// B: 8 off 4 balls = 12.0 rpo, conceded 6 off 6 balls = 6.0 rpo -> +6.0000 ; A the mirror image
		mvc.perform(get(standings)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].team").value("Club B")).andExpect(jsonPath("$.data[0].rank").value(1))
				.andExpect(jsonPath("$.data[0].won").value(1)).andExpect(jsonPath("$.data[0].points").value(2.0))
				.andExpect(jsonPath("$.data[0].netRunRate").value(6.0))
				.andExpect(jsonPath("$.data[1].team").value("Club A")).andExpect(jsonPath("$.data[1].lost").value(1))
				.andExpect(jsonPath("$.data[1].netRunRate").value(-6.0));
	}
}
