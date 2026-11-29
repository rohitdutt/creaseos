package com.inningshq.creaseos;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import com.inningshq.creaseos.finance.FinanceService;
import com.inningshq.creaseos.finance.WebhookSignature;
import com.inningshq.creaseos.tournament.MatchStatus;
import com.inningshq.creaseos.tournament.TournamentRepositories.MatchRepository;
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
class FinanceLedgerTests {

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
	MatchRepository matchRepo;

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

	static final String SECRET = "test-webhook-secret-0123456789";

	org.springframework.test.web.servlet.ResultActions webhook(String json, String secret) throws Exception {
		byte[] b = json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
		return mvc.perform(post("/api/v1/webhooks/razorpay").contentType("application/json").content(b)
				.header("X-Razorpay-Signature", WebhookSignature.sign(b, secret)));
	}

	static String captured(String order, String pay, long amount) {
		return "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"" + pay + "\",\"order_id\":\"" + order
				+ "\",\"amount\":" + amount + ",\"status\":\"captured\"}}}}";
	}

	org.springframework.test.web.servlet.ResultActions order(ApiTestSupport api, String key, String body, TestUser as) throws Exception {
		return mvc.perform(post("/api/v1/finance/orders").contentType("application/json").content(body)
				.header("Idempotency-Key", key).header("Authorization", "Bearer " + as.token()));
	}

	org.springframework.test.web.servlet.ResultActions putJson(String url, String body, TestUser as) throws Exception {
		return mvc.perform(put(url).contentType("application/json").content(body).header("Authorization", "Bearer " + as.token()));
	}

	@Test
	void paymentsPostBalancedJournalsOnceAndRefundsReverseThem() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("f");
		UUID idca = org("idca_" + s, OrgType.DIVISION, null);
		TestUser admin = api.registerAndLogin("IDCA Admin");
		TestUser payer = api.registerAndLogin("Club Manager");
		grant(admin, idca, Role.ORG_ADMIN);

		// only an administrator may configure money
		putJson("/api/v1/finance/settings/" + idca, "{\"gstRateBps\":1800}", payer).andExpect(status().isForbidden());
		putJson("/api/v1/finance/settings/" + idca, "{\"gstRateBps\":1800,\"gstInclusive\":false}", admin).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.gstRateBps").value(1800));
		String orderBody = "{\"orgId\":\"" + idca + "\",\"txnType\":\"CLUB_AFFILIATION\"}";
		order(api, "k1", orderBody, payer).andExpect(status().isUnprocessableEntity())
				.andExpect(jsonPath("$.error.code").value("FEE_NOT_CONFIGURED"));
		putJson("/api/v1/finance/fees", "{\"orgId\":\"" + idca + "\",\"txnType\":\"CLUB_AFFILIATION\",\"amountPaise\":100000}", payer)
				.andExpect(status().isForbidden());
		putJson("/api/v1/finance/fees", "{\"orgId\":\"" + idca + "\",\"txnType\":\"CLUB_AFFILIATION\",\"amountPaise\":100000}", admin)
				.andExpect(status().isNoContent());

		// the fee comes from the schedule, GST (18%, exclusive) is added by the server
		var o1 = order(api, "k1", orderBody, payer).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.basePaise").value(100000)).andExpect(jsonPath("$.data.gstPaise").value(18000))
				.andExpect(jsonPath("$.data.amountPaise").value(118000)).andExpect(jsonPath("$.data.status").value("PENDING"));
		String txn = ApiTestSupport.read(o1, "$.data.transactionId");
		String orderId = ApiTestSupport.read(o1, "$.data.razorpayOrderId");
		// a retry with the same key is the same order; the same key for a different order is refused
		var o2 = order(api, "k1", orderBody, payer).andExpect(status().isCreated());
		assertThat((String) ApiTestSupport.read(o2, "$.data.razorpayOrderId")).isEqualTo(orderId);
		order(api, "k1", "{\"orgId\":\"" + idca + "\",\"txnType\":\"DONATION\",\"amountPaise\":500}", payer)
				.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("IDEMPOTENCY_MISMATCH"));
		mvc.perform(post("/api/v1/finance/orders").contentType("application/json").content(orderBody)
				.header("Authorization", "Bearer " + payer.token())).andExpect(status().isBadRequest());
		// donations carry no GST and need an amount
		order(api, "d1", "{\"orgId\":\"" + idca + "\",\"txnType\":\"DONATION\"}", payer).andExpect(status().isUnprocessableEntity());
		order(api, "d1", "{\"orgId\":\"" + idca + "\",\"txnType\":\"DONATION\",\"amountPaise\":50000}", payer)
				.andExpect(status().isCreated()).andExpect(jsonPath("$.data.gstPaise").value(0)).andExpect(jsonPath("$.data.amountPaise").value(50000));

		// webhook: signature first, then the capture posts once however often it is replayed
		String hook = captured(orderId, "pay_abc1", 118000);
		webhook(hook, "wrong-secret-wrong-secret-wrong").andExpect(status().isUnauthorized());
		mvc.perform(post("/api/v1/webhooks/razorpay").contentType("application/json").content(hook)).andExpect(status().isUnauthorized());
		webhook(captured(orderId, "pay_abc1", 117999), SECRET).andExpect(status().isOk()).andExpect(content().string("AMOUNT_MISMATCH"));
		webhook(hook, SECRET).andExpect(status().isOk()).andExpect(content().string("CAPTURED"));
		webhook(hook, SECRET).andExpect(status().isOk()).andExpect(content().string("DUPLICATE"));
		webhook(captured("order_unknown", "pay_zzz", 1), SECRET).andExpect(status().isOk()).andExpect(content().string("UNKNOWN_ORDER"));

		api.get("/api/v1/finance/ledger/balances?orgId=" + idca, payer).andExpect(status().isForbidden());
		api.get("/api/v1/finance/ledger/balances?orgId=" + idca, admin).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalDebitPaise").value(118000)).andExpect(jsonPath("$.data.totalCreditPaise").value(118000))
				.andExpect(jsonPath("$.data.accounts[?(@.account=='RAZORPAY_CLEARING')].debitPaise").value(118000))
				.andExpect(jsonPath("$.data.accounts[?(@.account=='INCOME_CLUB_AFFILIATION')].creditPaise").value(100000))
				.andExpect(jsonPath("$.data.accounts[?(@.account=='GST_PAYABLE')].creditPaise").value(18000));

		// settlement: bank 117,000 + gateway fee 1,000 clears 118,000; the same reference is not booked twice
		String settle = "{\"grossPaise\":118000,\"feePaise\":1000,\"reference\":\"setl_001\"}";
		api.postJson("/api/v1/finance/settlements?orgId=" + idca, settle, payer).andExpect(status().isForbidden());
		api.postJson("/api/v1/finance/settlements?orgId=" + idca, settle, admin).andExpect(status().isOk());
		api.postJson("/api/v1/finance/settlements?orgId=" + idca, settle, admin).andExpect(status().isOk());
		api.get("/api/v1/finance/ledger/balances?orgId=" + idca, admin)
				.andExpect(jsonPath("$.data.totalDebitPaise").value(236000)).andExpect(jsonPath("$.data.totalCreditPaise").value(236000))
				.andExpect(jsonPath("$.data.accounts[?(@.account=='BANK')].debitPaise").value(117000))
				.andExpect(jsonPath("$.data.accounts[?(@.account=='GATEWAY_FEE_EXPENSE')].debitPaise").value(1000));

		// refund: a reversing journal, never an edit; a second refund and the refund webhook change nothing
		api.postJson("/api/v1/finance/transactions/" + txn + "/refund", "{}", payer).andExpect(status().isForbidden());
		api.postJson("/api/v1/finance/transactions/" + txn + "/refund", "{}", admin).andExpect(status().isOk()).andExpect(jsonPath("$.data").value("REFUNDED"));
		api.postJson("/api/v1/finance/transactions/" + txn + "/refund", "{}", admin).andExpect(status().isOk()).andExpect(jsonPath("$.data").value("DUPLICATE"));
		webhook("{\"event\":\"refund.processed\",\"payload\":{\"refund\":{\"entity\":{\"id\":\"rfnd_1\",\"payment_id\":\"pay_abc1\"}}}}", SECRET)
				.andExpect(status().isOk()).andExpect(content().string("DUPLICATE"));
		api.get("/api/v1/finance/ledger/balances?orgId=" + idca, admin)
				.andExpect(jsonPath("$.data.totalDebitPaise").value(354000)).andExpect(jsonPath("$.data.totalCreditPaise").value(354000))
				.andExpect(jsonPath("$.data.accounts[?(@.account=='INCOME_CLUB_AFFILIATION')].debitPaise").value(100000));

		// CSV export for the association's accountant
		String csv = api.get("/api/v1/finance/ledger/export.csv?orgId=" + idca, admin).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		assertThat(csv).startsWith("posted_at,journal_id,kind,account,debit_paise,credit_paise,txn_id,memo");
		assertThat(csv.lines().count()).isEqualTo(1 + 3 + 3 + 3); // header, then capture, settlement and refund (3 lines each)
	}

	@Test
	void csvCellsCannotCarryFormulas() {
		assertThat(FinanceService.csv("=HYPERLINK(\"x\")")).isEqualTo("\"'=HYPERLINK(\"\"x\"\")\"");
		assertThat(FinanceService.csv("+1")).startsWith("\"'");
		assertThat(FinanceService.csv("plain, text")).isEqualTo("\"plain, text\"");
		assertThat(FinanceService.csv(null)).isEmpty();
	}

	@Test
	void honorariumsAccrueWithTdsOnceTheThresholdIsPassedAndPayOutClearsThePayable() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String s = ApiTestSupport.unique("h");
		UUID idca = org("idca_" + s, OrgType.DIVISION, null);
		UUID clubA = org("club_a_" + s, OrgType.CLUB, idca);
		UUID clubB = org("club_b_" + s, OrgType.CLUB, idca);
		TestUser admin = api.registerAndLogin("IDCA Admin");
		TestUser scorer = api.registerAndLogin("Scorer");
		TestUser umpire = api.registerAndLogin("Umpire");
		grant(admin, idca, Role.ORG_ADMIN);
		grant(scorer, idca, Role.SCORER);
		grant(umpire, idca, Role.UMPIRE);
		String season = ApiTestSupport.read(api.postJson("/api/v1/orgs/" + idca + "/seasons",
				"{\"name\":\"2026-27\",\"startDate\":\"2026-04-01\",\"endDate\":\"2027-03-31\",\"ageCutoffDate\":\"2026-09-01\"}", admin)
				.andExpect(status().isCreated()), "$.data.id");
		String t = ApiTestSupport.read(api.postJson("/api/v1/tournaments", "{\"hostOrgId\":\"" + idca + "\",\"seasonId\":\"" + season
				+ "\",\"name\":\"League\",\"competitionLevel\":\"INTER_CLUB\",\"ageGroup\":\"SENIOR\",\"format\":\"T20\"}", admin)
				.andExpect(status().isCreated()), "$.data.id");
		String teamA = ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t + "/teams",
				"{\"representingOrgId\":\"" + clubA + "\",\"teamName\":\"Club A\"}", admin).andExpect(status().isCreated()), "$.data.id");
		String teamB = ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t + "/teams",
				"{\"representingOrgId\":\"" + clubB + "\",\"teamName\":\"Club B\"}", admin).andExpect(status().isCreated()), "$.data.id");
		List<String> matches = new ArrayList<>();
		for (int day = 5; day <= 7; day++) {
			matches.add(ApiTestSupport.read(api.postJson("/api/v1/tournaments/" + t + "/matches", "{\"homeTeamId\":\"" + teamA + "\",\"awayTeamId\":\""
					+ teamB + "\",\"scheduledStart\":\"2026-12-0" + day + "T04:30:00Z\",\"assignedScorerId\":\"" + scorer.id()
					+ "\",\"umpire1Id\":\"" + umpire.id() + "\"}", admin).andExpect(status().isCreated()), "$.data.id"));
		}
		// threshold Rs 600, TDS 10% with PAN, 20% without; scorer Rs 500 a match, umpire Rs 400
		putJson("/api/v1/finance/settings/" + idca, "{\"tdsThresholdPaise\":60000,\"tdsRateBps\":1000,\"tdsNoPanRateBps\":2000}", admin).andExpect(status().isOk());
		putJson("/api/v1/tournaments/" + t + "/honorarium-rates", "{\"rates\":[{\"role\":\"SCORER\",\"amountPaise\":50000},{\"role\":\"UMPIRE\",\"amountPaise\":40000}]}", scorer)
				.andExpect(status().isForbidden());
		putJson("/api/v1/tournaments/" + t + "/honorarium-rates", "{\"rates\":[{\"role\":\"SCORER\",\"amountPaise\":50000},{\"role\":\"UMPIRE\",\"amountPaise\":40000}]}", admin)
				.andExpect(status().isNoContent());

		String calc1 = "/api/v1/finance/honorariums/calculate/" + matches.get(0);
		api.postJson(calc1, "{}", admin).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("NOT_LOCKED"));
		for (String m : matches) {
			var cm = matchRepo.findById(UUID.fromString(m)).orElseThrow();
			cm.setStatus(MatchStatus.LOCKED);
			matchRepo.saveAndFlush(cm);
		}
		api.postJson(calc1, "{}", scorer).andExpect(status().isForbidden());

		// match 1: Rs 500 and Rs 400, both below the threshold, no TDS
		String first = api.postJson(calc1, "{}", admin).andExpect(status().isOk()).andExpect(jsonPath("$.data.lines.length()").value(2))
				.andExpect(jsonPath("$.data.lines[0].grossPaise").value(50000)).andExpect(jsonPath("$.data.lines[0].tdsPaise").value(0))
				.andExpect(jsonPath("$.data.lines[0].created").value(true)).andReturn().getResponse().getContentAsString();
		// the same call again creates nothing
		api.postJson(calc1, "{}", admin).andExpect(jsonPath("$.data.lines[0].created").value(false));
		// match 2: scorer's total is now Rs 1,000, over Rs 600, no PAN on file: 20% of the whole Rs 1,000
		api.postJson("/api/v1/finance/honorariums/calculate/" + matches.get(1), "{}", admin)
				.andExpect(jsonPath("$.data.lines[0].tdsPaise").value(20000)).andExpect(jsonPath("$.data.lines[0].netPaise").value(30000))
				.andExpect(jsonPath("$.data.lines[1].tdsPaise").value(16000));
		// with a PAN the rate drops to 10% and only the new payment is taxed (earlier ones were caught up)
		putJson("/api/v1/finance/tax-profile", "{\"pan\":\"ABCDE1234F\"}", scorer).andExpect(status().isNoContent());
		putJson("/api/v1/finance/tax-profile", "{\"pan\":\"bad\"}", scorer).andExpect(status().isBadRequest());
		api.postJson("/api/v1/finance/honorariums/calculate/" + matches.get(2), "{}", admin)
				.andExpect(jsonPath("$.data.lines[0].tdsPaise").value(5000)).andExpect(jsonPath("$.data.lines[0].netPaise").value(45000));

		// everything balances; payable = net owed, TDS payable = tax held
		api.get("/api/v1/finance/ledger/balances?orgId=" + idca, admin).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.accounts[?(@.account=='HONORARIUM_EXPENSE')].debitPaise").value(50000 * 3 + 40000 * 3))
				.andExpect(jsonPath("$.data.accounts[?(@.account=='TDS_PAYABLE')].creditPaise").value(20000 + 16000 + 5000 + 8000)); // umpire has no PAN: 20% of the Rs 400 added in match 3
		String txnId = com.jayway.jsonpath.JsonPath.read(first, "$.data.lines[0].transactionId");
		api.postJson("/api/v1/finance/honorariums/" + txnId + "/pay", "{\"reference\":\"UTR123456\"}", scorer).andExpect(status().isForbidden());
		api.postJson("/api/v1/finance/honorariums/" + txnId + "/pay", "{\"reference\":\"UTR123456\"}", admin).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PAID_OUT"));
		api.postJson("/api/v1/finance/honorariums/" + txnId + "/pay", "{\"reference\":\"UTR123456\"}", admin).andExpect(status().isOk());
		api.get("/api/v1/finance/ledger/balances?orgId=" + idca, admin)
				.andExpect(jsonPath("$.data.accounts[?(@.account=='BANK')].creditPaise").value(50000))
				.andExpect(jsonPath("$.data.totalDebitPaise").value(320000)).andExpect(jsonPath("$.data.totalCreditPaise").value(320000));
	}
}
