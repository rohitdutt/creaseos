package com.inningshq.creaseos.finance;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.finance.FinanceDtos.*;
import com.inningshq.creaseos.finance.FinanceRepositories.*;
import com.inningshq.creaseos.finance.LedgerService.Line;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.security.OrgScopeEvaluator;
import com.inningshq.creaseos.tournament.CricketMatch;
import com.inningshq.creaseos.tournament.MatchStatus;
import com.inningshq.creaseos.tournament.Tournament;
import com.inningshq.creaseos.tournament.TournamentRepositories.MatchRepository;
import com.inningshq.creaseos.tournament.TournamentRepositories.TournamentRepository;
import com.inningshq.creaseos.user.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FinanceService {

	private static final Logger log = LoggerFactory.getLogger(FinanceService.class);
	private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

	private final SettingsRepository settings;
	private final FeeRepository fees;
	private final RateRepository rates;
	private final TaxProfileRepository taxProfiles;
	private final TransactionRepository txns;
	private final AccountRepository accounts;
	private final JournalRepository journals;
	private final EntryRepository entries;
	private final LedgerService ledger;
	private final PaymentGateway gateway;
	private final OrgRepository orgs;
	private final TournamentRepository tournaments;
	private final MatchRepository matches;
	private final UserRepository users;
	private final OrgScopeEvaluator scope;

	public FinanceService(SettingsRepository settings, FeeRepository fees, RateRepository rates,
			TaxProfileRepository taxProfiles, TransactionRepository txns, AccountRepository accounts,
			JournalRepository journals, EntryRepository entries, LedgerService ledger, PaymentGateway gateway,
			OrgRepository orgs, TournamentRepository tournaments, MatchRepository matches, UserRepository users,
			OrgScopeEvaluator scope) {
		this.settings = settings;
		this.fees = fees;
		this.rates = rates;
		this.taxProfiles = taxProfiles;
		this.txns = txns;
		this.accounts = accounts;
		this.journals = journals;
		this.entries = entries;
		this.ledger = ledger;
		this.gateway = gateway;
		this.orgs = orgs;
		this.tournaments = tournaments;
		this.matches = matches;
		this.users = users;
		this.scope = scope;
	}

	// ---- configuration ----------------------------------------------------------------------------------------

	@Transactional
	public SettingsView putSettings(UUID orgId, SettingsRequest req, UUID caller) {
		requireOrg(orgId);
		scope.requireAdminister(caller, orgId);
		FinanceSettings s = settings.findById(orgId).orElseGet(() -> {
			FinanceSettings n = new FinanceSettings();
			n.setOrgId(orgId);
			return n;
		});
		if (req.gstRateBps() != null) {
			s.setGstRateBps(req.gstRateBps());
		}
		if (req.gstInclusive() != null) {
			s.setGstInclusive(req.gstInclusive());
		}
		if (req.tdsRateBps() != null) {
			s.setTdsRateBps(req.tdsRateBps());
		}
		if (req.tdsNoPanRateBps() != null) {
			s.setTdsNoPanRateBps(req.tdsNoPanRateBps());
		}
		if (req.tdsThresholdPaise() != null) {
			s.setTdsThresholdPaise(req.tdsThresholdPaise());
		}
		s.setUpdatedAt(Instant.now());
		return view(settings.save(s));
	}

	@Transactional(readOnly = true)
	public SettingsView getSettings(UUID orgId, UUID caller) {
		requireOrg(orgId);
		scope.requireAdminister(caller, orgId);
		return view(settings.findById(orgId).orElseGet(() -> {
			FinanceSettings n = new FinanceSettings();
			n.setOrgId(orgId);
			return n;
		}));
	}

	@Transactional
	public void putFee(FeeRequest req, UUID caller) {
		requireOrg(req.orgId());
		scope.requireAdminister(caller, req.orgId());
		if (!req.txnType().scheduled()) {
			throw unprocessable("NOT_A_FEE", "Only affiliation, entry and registration fees have a schedule");
		}
		if (req.tournamentId() != null) {
			Tournament t = tournaments.findById(req.tournamentId()).orElseThrow(() -> notFound("Tournament"));
			if (!t.getHostOrgId().equals(req.orgId())) {
				throw unprocessable("TOURNAMENT_ORG", "The tournament is hosted by a different organization");
			}
		}
		FeeSchedule f = fees.find(req.orgId(), req.txnType(), req.tournamentId()).orElseGet(() -> {
			FeeSchedule n = new FeeSchedule();
			n.setOrgId(req.orgId());
			n.setTxnType(req.txnType());
			n.setTournamentId(req.tournamentId());
			return n;
		});
		f.setAmountPaise(req.amountPaise());
		fees.save(f);
	}

	@Transactional
	public void putRates(UUID tournamentId, RatesRequest req, UUID caller) {
		Tournament t = tournaments.findById(tournamentId).orElseThrow(() -> notFound("Tournament"));
		scope.requireAdminister(caller, t.getHostOrgId());
		for (RateInput r : req.rates()) {
			HonorariumRate hr = rates.findById(new HonorariumRate.Key(tournamentId, r.role())).orElseGet(() -> {
				HonorariumRate n = new HonorariumRate();
				n.setId(new HonorariumRate.Key(tournamentId, r.role()));
				return n;
			});
			hr.setAmountPaise(r.amountPaise());
			rates.save(hr);
		}
	}

	@Transactional
	public void putTaxProfile(UUID userId, TaxProfileRequest req) {
		TaxProfile p = taxProfiles.findById(userId).orElseGet(() -> {
			TaxProfile n = new TaxProfile();
			n.setUserId(userId);
			return n;
		});
		p.setPan(req.pan());
		p.setUpdatedAt(Instant.now());
		taxProfiles.save(p);
	}

	// ---- payments ---------------------------------------------------------------------------------------------

	@Transactional
	public OrderView createOrder(UUID payerId, String idempotencyKey, OrderRequest req) {
		if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 80) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED", "Send an Idempotency-Key header of 1 to 80 characters");
		}
		String key = payerId + ":" + idempotencyKey;
		var prior = txns.findByIdempotencyKey(key);
		if (prior.isPresent()) {
			FinanceTransaction p = prior.get();
			boolean same = p.getOrgId().equals(req.orgId()) && p.getTxnType() == req.txnType()
					&& java.util.Objects.equals(p.getTournamentId(), req.tournamentId())
					&& (req.amountPaise() == null || req.txnType().scheduled() || p.getBasePaise() == req.amountPaise());
			if (!same) {
				throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_MISMATCH", "This Idempotency-Key was used for a different order");
			}
			return orderView(p);
		}
		requireOrg(req.orgId());
		if (req.txnType() == TxnType.OFFICIAL_HONORARIUM) {
			throw unprocessable("NOT_PAYABLE", "Honorariums are calculated from matches, not paid in");
		}
		long entered = enteredAmount(req);
		FinanceSettings s = settings.findById(req.orgId()).orElseGet(FinanceSettings::new);
		long base;
		long gst = 0;
		long total;
		int rate = req.txnType().gstApplies() ? s.getGstRateBps() : 0;
		if (rate == 0) {
			base = entered;
			total = entered;
		} else if (s.isGstInclusive()) {
			total = entered;
			base = divRound(entered * 10_000L, 10_000L + rate);
			gst = total - base;
		} else {
			base = entered;
			gst = divRound(entered * rate, 10_000L);
			total = base + gst;
		}
		FinanceTransaction t = new FinanceTransaction();
		t.setOrgId(req.orgId());
		t.setPayerUserId(payerId);
		t.setTxnType(req.txnType());
		t.setTournamentId(req.tournamentId());
		t.setBasePaise(base);
		t.setGstPaise(gst);
		t.setAmountPaise(total);
		t.setIdempotencyKey(key);
		t.setStatus(TxnStatus.PENDING);
		t.setRazorpayOrderId(gateway.createOrder(req.orgId(), total, "txn_" + UUID.randomUUID().toString().substring(0, 18)));
		return orderView(txns.saveAndFlush(t));
	}

	private long enteredAmount(OrderRequest req) {
		if (req.txnType().scheduled()) {
			UUID tid = req.tournamentId();
			if (req.txnType() == TxnType.TOURNAMENT_ENTRY && tid == null) {
				throw unprocessable("TOURNAMENT_REQUIRED", "A tournament entry needs tournamentId");
			}
			return fees.find(req.orgId(), req.txnType(), tid)
					.or(() -> tid == null ? java.util.Optional.empty() : fees.findOrgWide(req.orgId(), req.txnType()))
					.map(FeeSchedule::getAmountPaise)
					.orElseThrow(() -> unprocessable("FEE_NOT_CONFIGURED", "No fee is set for this payment"));
		}
		if (req.amountPaise() == null) {
			throw unprocessable("AMOUNT_REQUIRED", "amountPaise is required for donations and sponsorships");
		}
		return req.amountPaise();
	}

	/** Gateway says the payment was captured. Safe to call any number of times for the same payment. */
	@Transactional
	public String onCaptured(String orderId, String paymentId, long amountPaise) {
		FinanceTransaction found = txns.findByRazorpayOrderId(orderId).orElse(null);
		if (found == null) {
			return "UNKNOWN_ORDER";
		}
		FinanceTransaction t = txns.lockById(found.getId()).orElseThrow();
		if (t.getStatus() == TxnStatus.CAPTURED || t.getStatus() == TxnStatus.REFUNDED || t.getStatus() == TxnStatus.PAID_OUT) {
			return "DUPLICATE";
		}
		if (t.getAmountPaise() != amountPaise) {
			log.error("Captured amount {} does not match order {} amount {}; not posted", amountPaise, orderId, t.getAmountPaise());
			return "AMOUNT_MISMATCH";
		}
		t.setRazorpayPaymentId(paymentId);
		t.setStatus(TxnStatus.CAPTURED);
		txns.saveAndFlush(t);
		ledger.post(t.getOrgId(), "capture:" + t.getId(), "PAYMENT_CAPTURED", t.getId(), null, null,
				t.getTxnType() + " " + paymentId, List.of(Line.dr(LedgerService.CLEARING, t.getAmountPaise()),
						Line.cr(LedgerService.income(t.getTxnType()), t.getBasePaise()),
						Line.cr(LedgerService.GST_PAYABLE, t.getGstPaise())));
		return "CAPTURED";
	}

	@Transactional
	public String onFailed(String orderId) {
		FinanceTransaction found = txns.findByRazorpayOrderId(orderId).orElse(null);
		if (found == null) {
			return "UNKNOWN_ORDER";
		}
		FinanceTransaction t = txns.lockById(found.getId()).orElseThrow();
		if (t.getStatus() == TxnStatus.PENDING || t.getStatus() == TxnStatus.CREATED) {
			t.setStatus(TxnStatus.FAILED);
			txns.save(t);
		}
		return "FAILED";
	}

	/** Records a refund that was issued at the gateway: status REFUNDED plus a reversing journal. */
	@Transactional
	public String refund(UUID txnId, UUID callerOrNull) {
		FinanceTransaction t = txns.lockById(txnId).orElseThrow(() -> notFound("Transaction"));
		if (callerOrNull != null) {
			scope.requireAdminister(callerOrNull, t.getOrgId());
		}
		if (t.getStatus() == TxnStatus.REFUNDED) {
			return "DUPLICATE";
		}
		if (t.getStatus() != TxnStatus.CAPTURED) {
			throw new ApiException(HttpStatus.CONFLICT, "NOT_REFUNDABLE", "Only a captured payment can be refunded");
		}
		LedgerJournal original = journals.findByIdempotencyKey("capture:" + t.getId()).orElseThrow();
		ledger.reverse(original, "refund:" + t.getId(), "REFUND", callerOrNull, "Refund of " + t.getRazorpayPaymentId());
		t.setStatus(TxnStatus.REFUNDED);
		txns.save(t);
		return "REFUNDED";
	}

	@Transactional
	public String refundByPayment(String paymentId) {
		return txns.findByRazorpayPaymentId(paymentId).map(x -> refund(x.getId(), null)).orElse("UNKNOWN_PAYMENT");
	}

	/** Bank received a Razorpay settlement: clears the gateway balance, books the gateway fee. */
	@Transactional
	public JournalView settlement(UUID orgId, SettlementRequest req, UUID caller) {
		requireOrg(orgId);
		scope.requireAdminister(caller, orgId);
		if (req.feePaise() >= req.grossPaise()) {
			throw unprocessable("FEE_TOO_HIGH", "The gateway fee must be below the gross settlement");
		}
		LedgerJournal j = ledger.post(orgId, "settlement:" + orgId + ":" + req.reference(), "SETTLEMENT", null, null, caller,
				"Razorpay settlement " + req.reference(), List.of(Line.dr(LedgerService.BANK, req.grossPaise() - req.feePaise()),
						Line.dr(LedgerService.GATEWAY_FEE, req.feePaise()), Line.cr(LedgerService.CLEARING, req.grossPaise())));
		return new JournalView(j.getId(), j.getKind());
	}

	// ---- honorariums ------------------------------------------------------------------------------------------

	@Transactional
	public HonorariumResult calculateHonorariums(UUID matchId, UUID caller) {
		CricketMatch m = matches.lockById(matchId).orElseThrow(() -> notFound("Match"));
		Tournament t = tournaments.findById(m.getTournamentId()).orElseThrow(() -> notFound("Tournament"));
		scope.requireAdminister(caller, t.getHostOrgId());
		if (m.getStatus() != MatchStatus.LOCKED) {
			throw new ApiException(HttpStatus.CONFLICT, "NOT_LOCKED", "Honorariums are calculated after the match is locked");
		}
		Map<String, Long> rateByRole = rates.forTournament(t.getId()).stream()
				.collect(Collectors.toMap(r -> r.getId().getRole(), HonorariumRate::getAmountPaise));
		FinanceSettings s = settings.findById(t.getHostOrgId()).orElseGet(FinanceSettings::new);
		Map<String, UUID> slots = new java.util.LinkedHashMap<>();
		slots.put("scorer", m.getAssignedScorerId());
		slots.put("umpire1", m.getUmpire1Id());
		slots.put("umpire2", m.getUmpire2Id());
		slots.put("referee", m.getMatchRefereeId());
		Map<String, String> roleOfSlot = Map.of("scorer", "SCORER", "umpire1", "UMPIRE", "umpire2", "UMPIRE", "referee", "MATCH_REFEREE");
		List<HonorariumLine> lines = new ArrayList<>();
		List<String> skipped = new ArrayList<>();
		for (var e : slots.entrySet()) {
			String role = roleOfSlot.get(e.getKey());
			UUID payee = e.getValue();
			if (payee == null) {
				continue;
			}
			Long gross = rateByRole.get(role);
			if (gross == null) {
				skipped.add(role + ": no honorarium rate set for this tournament");
				continue;
			}
			String key = "honorarium:" + matchId + ":" + e.getKey();
			var existing = txns.findByIdempotencyKey(key);
			if (existing.isPresent()) {
				lines.add(line(existing.get(), false));
				continue;
			}
			FinanceTransaction x = new FinanceTransaction();
			x.setOrgId(t.getHostOrgId());
			x.setPayeeUserId(payee);
			x.setTxnType(TxnType.OFFICIAL_HONORARIUM);
			x.setTournamentId(t.getId());
			x.setMatchId(matchId);
			x.setPayeeRole(role);
			x.setBasePaise(gross);
			x.setAmountPaise(gross);
			x.setOccurredAt(m.getScheduledStart());
			x.setIdempotencyKey(key);
			x.setTdsPaise(tds(s, t.getHostOrgId(), payee, gross, m.getScheduledStart(), x));
			x = txns.saveAndFlush(x);
			ledger.post(t.getHostOrgId(), "accrual:" + x.getId(), "HONORARIUM_ACCRUED", x.getId(), null, caller,
					role + " honorarium for match " + matchId, List.of(Line.dr(LedgerService.HONORARIUM_EXPENSE, gross),
							Line.cr(LedgerService.HONORARIUM_PAYABLE, gross - x.getTdsPaise()),
							Line.cr(LedgerService.TDS_PAYABLE, x.getTdsPaise())));
			lines.add(line(x, true));
		}
		return new HonorariumResult(lines, skipped);
	}

	/**
	 * TDS once a payee's honorariums from this association pass the threshold in the financial year (April to March, IST):
	 * deduct on everything above what was already taxed, at the PAN rate, or the higher no-PAN rate.
	 */
	private long tds(FinanceSettings s, UUID orgId, UUID payee, long gross, Instant when, FinanceTransaction self) {
		LocalDate d = when.atZone(IST).toLocalDate();
		int fyStart = d.getMonthValue() >= 4 ? d.getYear() : d.getYear() - 1;
		Instant from = LocalDate.of(fyStart, 4, 1).atStartOfDay(IST).toInstant();
		Instant to = LocalDate.of(fyStart + 1, 4, 1).atStartOfDay(IST).toInstant();
		UUID none = self.getId() == null ? new UUID(0, 0) : self.getId();
		long prior = txns.honorariumGross(payee, orgId, from, to, none);
		// Once any earlier payment was taxed, the catch-up already covered everything before it.
		long alreadyTaxed = txns.honorariumTaxedCount(payee, orgId, from, to, none) > 0 ? prior : 0;
		long cumulative = prior + gross;
		if (cumulative <= s.getTdsThresholdPaise()) {
			return 0;
		}
		long taxable = cumulative - alreadyTaxed;
		int bps = taxProfiles.existsById(payee) ? s.getTdsRateBps() : s.getTdsNoPanRateBps();
		return Math.min(gross, divRound(taxable * bps, 10_000L));
	}

	@Transactional
	public HonorariumLine payHonorarium(UUID txnId, PayoutRequest req, UUID caller) {
		FinanceTransaction t = txns.lockById(txnId).orElseThrow(() -> notFound("Transaction"));
		if (t.getTxnType() != TxnType.OFFICIAL_HONORARIUM) {
			throw unprocessable("NOT_HONORARIUM", "Not an honorarium");
		}
		scope.requireAdminister(caller, t.getOrgId());
		if (t.getStatus() == TxnStatus.PAID_OUT) {
			return line(t, false);
		}
		long net = t.getAmountPaise() - t.getTdsPaise();
		ledger.post(t.getOrgId(), "payout:" + t.getId(), "HONORARIUM_PAID", t.getId(), null, caller,
				"Payout " + req.reference(), List.of(Line.dr(LedgerService.HONORARIUM_PAYABLE, net), Line.cr(LedgerService.BANK, net)));
		t.setStatus(TxnStatus.PAID_OUT);
		return line(txns.save(t), false);
	}

	// ---- reports ----------------------------------------------------------------------------------------------

	@Transactional(readOnly = true)
	public Balances balances(UUID orgId, UUID caller) {
		requireOrg(orgId);
		scope.requireAdminister(caller, orgId);
		List<BalanceRow> rows = entries.balances(orgId).stream()
				.map(b -> new BalanceRow(b.getAccount(), b.getType(), b.getDebit(), b.getCredit())).toList();
		return new Balances(rows, rows.stream().mapToLong(BalanceRow::debitPaise).sum(), rows.stream().mapToLong(BalanceRow::creditPaise).sum());
	}

	@Transactional(readOnly = true)
	public String exportCsv(UUID orgId, Instant from, Instant to, UUID caller) {
		requireOrg(orgId);
		scope.requireAdminister(caller, orgId);
		StringBuilder sb = new StringBuilder("posted_at,journal_id,kind,account,debit_paise,credit_paise,txn_id,memo\n");
		for (var r : entries.rows(orgId, from, to)) {
			sb.append(r.getPostedAt()).append(',').append(r.getJournalId()).append(',').append(csv(r.getKind())).append(',')
					.append(csv(r.getAccount())).append(',').append(r.getDebit()).append(',').append(r.getCredit()).append(',')
					.append(r.getTxnId() == null ? "" : r.getTxnId()).append(',').append(csv(r.getMemo())).append('\n');
		}
		return sb.toString();
	}

	/** Quotes the cell and defuses spreadsheet formulas (a memo starting with = + - @ would otherwise execute). */
	public static String csv(String v) {
		if (v == null) {
			return "";
		}
		String s = v;
		if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) {
			s = "'" + s;
		}
		return "\"" + s.replace("\"", "\"\"") + "\"";
	}

	// ---- helpers ----------------------------------------------------------------------------------------------

	private OrderView orderView(FinanceTransaction t) {
		return new OrderView(t.getId(), t.getRazorpayOrderId(), gateway.publicKeyId(t.getOrgId()), t.getBasePaise(),
				t.getGstPaise(), t.getAmountPaise(), t.getCurrency(), t.getStatus());
	}

	private static HonorariumLine line(FinanceTransaction t, boolean created) {
		return new HonorariumLine(t.getId(), t.getPayeeUserId(), t.getPayeeRole(), t.getAmountPaise(), t.getTdsPaise(),
				t.getAmountPaise() - t.getTdsPaise(), created, t.getStatus());
	}

	private static SettingsView view(FinanceSettings s) {
		return new SettingsView(s.getOrgId(), s.getGstRateBps(), s.isGstInclusive(), s.getTdsRateBps(), s.getTdsNoPanRateBps(),
				s.getTdsThresholdPaise());
	}

	static long divRound(long num, long den) {
		return (num + den / 2) / den;
	}

	private void requireOrg(UUID orgId) {
		orgs.findById(orgId).orElseThrow(() -> notFound("Organization"));
	}

	private static ApiException unprocessable(String code, String msg) {
		return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, msg);
	}

	private static ApiException notFound(String what) {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found");
	}
}
