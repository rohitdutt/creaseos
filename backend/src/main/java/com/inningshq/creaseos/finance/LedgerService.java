package com.inningshq.creaseos.finance;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.finance.FinanceRepositories.AccountRepository;
import com.inningshq.creaseos.finance.FinanceRepositories.EntryRepository;
import com.inningshq.creaseos.finance.FinanceRepositories.JournalRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only writer of the ledger. A journal is a set of lines that must balance (sum of debits = sum of credits),
 * is posted once per idempotency key, and is never changed afterwards. A correction is a reversing journal.
 */
@Service
public class LedgerService {

	public record Line(String account, long debit, long credit) {
		public static Line dr(String account, long paise) {
			return new Line(account, paise, 0);
		}

		public static Line cr(String account, long paise) {
			return new Line(account, 0, paise);
		}
	}

	private record Def(String name, AccountType type) {
	}

	public static final String CLEARING = "RAZORPAY_CLEARING";
	public static final String BANK = "BANK";
	public static final String GST_PAYABLE = "GST_PAYABLE";
	public static final String GATEWAY_FEE = "GATEWAY_FEE_EXPENSE";
	public static final String HONORARIUM_EXPENSE = "HONORARIUM_EXPENSE";
	public static final String HONORARIUM_PAYABLE = "HONORARIUM_PAYABLE";
	public static final String TDS_PAYABLE = "TDS_PAYABLE";

	public static String income(TxnType t) {
		return "INCOME_" + t.name();
	}

	private static final Map<String, Def> CATALOG = new java.util.HashMap<>();

	static {
		CATALOG.put(CLEARING, new Def("Razorpay clearing", AccountType.ASSET));
		CATALOG.put(BANK, new Def("Bank", AccountType.ASSET));
		CATALOG.put(GST_PAYABLE, new Def("GST payable", AccountType.LIABILITY));
		CATALOG.put(GATEWAY_FEE, new Def("Gateway fee expense", AccountType.EXPENSE));
		CATALOG.put(HONORARIUM_EXPENSE, new Def("Honorarium expense", AccountType.EXPENSE));
		CATALOG.put(HONORARIUM_PAYABLE, new Def("Honorarium payable", AccountType.LIABILITY));
		CATALOG.put(TDS_PAYABLE, new Def("TDS payable", AccountType.LIABILITY));
		for (TxnType t : TxnType.values()) {
			if (t != TxnType.OFFICIAL_HONORARIUM) {
				CATALOG.put(income(t), new Def("Income: " + t.name().toLowerCase().replace('_', ' '), AccountType.INCOME));
			}
		}
	}

	private final AccountRepository accounts;
	private final JournalRepository journals;
	private final EntryRepository entries;

	public LedgerService(AccountRepository accounts, JournalRepository journals, EntryRepository entries) {
		this.accounts = accounts;
		this.journals = journals;
		this.entries = entries;
	}

	/** Posts a balanced journal once per key; a repeat of the same key returns the original and posts nothing. */
	@Transactional(propagation = Propagation.MANDATORY)
	public LedgerJournal post(UUID orgId, String key, String kind, UUID txnId, UUID reverses, UUID by, String memo,
			List<Line> lines) {
		var existing = journals.findByIdempotencyKey(key);
		if (existing.isPresent()) {
			return existing.get();
		}
		List<Line> real = lines.stream().filter(l -> l.debit() > 0 || l.credit() > 0).toList();
		long dr = real.stream().mapToLong(Line::debit).sum();
		long cr = real.stream().mapToLong(Line::credit).sum();
		if (real.isEmpty() || dr != cr || real.stream().anyMatch(l -> l.debit() < 0 || l.credit() < 0
				|| (l.debit() > 0 && l.credit() > 0))) {
			throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "UNBALANCED_JOURNAL", "Journal does not balance");
		}
		LedgerJournal j = new LedgerJournal();
		j.setOrgId(orgId);
		j.setIdempotencyKey(key);
		j.setKind(kind);
		j.setTxnId(txnId);
		j.setReversesJournalId(reverses);
		j.setPostedBy(by);
		j.setMemo(memo);
		j = journals.saveAndFlush(j);
		List<LedgerEntry> rows = new ArrayList<>();
		for (Line l : real) {
			LedgerEntry e = new LedgerEntry();
			e.setJournalId(j.getId());
			e.setAccountId(account(orgId, l.account()).getId());
			e.setDebitPaise(l.debit());
			e.setCreditPaise(l.credit());
			rows.add(e);
		}
		entries.saveAllAndFlush(rows);
		return j;
	}

	/** Posts the exact mirror image of an earlier journal. At most one reversal can exist per journal. */
	@Transactional(propagation = Propagation.MANDATORY)
	public LedgerJournal reverse(LedgerJournal original, String key, String kind, UUID by, String memo) {
		Map<UUID, String> codes = accounts.findAllById(entries.findByJournalId(original.getId()).stream()
				.map(LedgerEntry::getAccountId).collect(Collectors.toSet())).stream()
				.collect(Collectors.toMap(LedgerAccount::getId, LedgerAccount::getCode));
		List<Line> mirror = entries.findByJournalId(original.getId()).stream()
				.map(e -> new Line(codes.get(e.getAccountId()), e.getCreditPaise(), e.getDebitPaise())).toList();
		return post(original.getOrgId(), key, kind, original.getTxnId(), original.getId(), by, memo, mirror);
	}

	private LedgerAccount account(UUID orgId, String code) {
		Def d = CATALOG.get(code);
		if (d == null) {
			throw new IllegalArgumentException("Unknown ledger account " + code);
		}
		return accounts.findByOrgIdAndCode(orgId, code).orElseGet(() -> {
			accounts.insertIgnore(UUID.randomUUID(), orgId, code, d.name(), d.type().name());
			return accounts.findByOrgIdAndCode(orgId, code).orElseThrow();
		});
	}
}
