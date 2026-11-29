package com.inningshq.creaseos.finance;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public final class FinanceRepositories {

	private FinanceRepositories() {
	}

	public interface SettingsRepository extends JpaRepository<FinanceSettings, UUID> {
	}

	public interface FeeRepository extends JpaRepository<FeeSchedule, UUID> {
		@Query("select f from FeeSchedule f where f.orgId = :orgId and f.txnType = :type and f.active = true "
				+ "and (f.tournamentId = :tournamentId or (:tournamentId is null and f.tournamentId is null))")
		Optional<FeeSchedule> find(UUID orgId, TxnType type, UUID tournamentId);

		@Query("select f from FeeSchedule f where f.orgId = :orgId and f.txnType = :type and f.tournamentId is null")
		Optional<FeeSchedule> findOrgWide(UUID orgId, TxnType type);
	}

	public interface RateRepository extends JpaRepository<HonorariumRate, HonorariumRate.Key> {
		@Query("select r from HonorariumRate r where r.id.tournamentId = :tournamentId")
		List<HonorariumRate> forTournament(UUID tournamentId);
	}

	public interface TaxProfileRepository extends JpaRepository<TaxProfile, UUID> {
	}

	public interface TransactionRepository extends JpaRepository<FinanceTransaction, UUID> {
		Optional<FinanceTransaction> findByIdempotencyKey(String key);

		Optional<FinanceTransaction> findByRazorpayOrderId(String orderId);

		Optional<FinanceTransaction> findByRazorpayPaymentId(String paymentId);

		@Lock(LockModeType.PESSIMISTIC_WRITE)
		@Query("select t from FinanceTransaction t where t.id = :id")
		Optional<FinanceTransaction> lockById(UUID id);

		@Query("select coalesce(sum(t.amountPaise), 0) from FinanceTransaction t where t.payeeUserId = :payee and t.orgId = :orgId "
				+ "and t.txnType = com.inningshq.creaseos.finance.TxnType.OFFICIAL_HONORARIUM and t.occurredAt >= :from and t.occurredAt < :to "
				+ "and t.id <> :excluding")
		long honorariumGross(UUID payee, UUID orgId, Instant from, Instant to, UUID excluding);

		@Query("select count(t) from FinanceTransaction t where t.payeeUserId = :payee and t.orgId = :orgId "
				+ "and t.txnType = com.inningshq.creaseos.finance.TxnType.OFFICIAL_HONORARIUM and t.tdsPaise > 0 and t.occurredAt >= :from "
				+ "and t.occurredAt < :to and t.id <> :excluding")
		long honorariumTaxedCount(UUID payee, UUID orgId, Instant from, Instant to, UUID excluding);

		List<FinanceTransaction> findByMatchId(UUID matchId);
	}

	public interface AccountRepository extends JpaRepository<LedgerAccount, UUID> {
		Optional<LedgerAccount> findByOrgIdAndCode(UUID orgId, String code);

		@Modifying
		@Query(value = "INSERT IGNORE INTO ledger_accounts (id, org_id, code, name, type) VALUES (:id, :orgId, :code, :name, :type)", nativeQuery = true)
		int insertIgnore(UUID id, UUID orgId, String code, String name, String type);
	}

	public interface JournalRepository extends JpaRepository<LedgerJournal, UUID> {
		Optional<LedgerJournal> findByIdempotencyKey(String key);

		List<LedgerJournal> findByTxnIdOrderByPostedAtAsc(UUID txnId);
	}

	public interface EntryRepository extends JpaRepository<LedgerEntry, UUID> {
		List<LedgerEntry> findByJournalId(UUID journalId);

		interface Row {
			Instant getPostedAt();

			UUID getJournalId();

			String getKind();

			String getAccount();

			long getDebit();

			long getCredit();

			UUID getTxnId();

			String getMemo();
		}

		@Query("select j.postedAt as postedAt, j.id as journalId, j.kind as kind, a.code as account, e.debitPaise as debit, "
				+ "e.creditPaise as credit, j.txnId as txnId, j.memo as memo from LedgerEntry e, LedgerJournal j, LedgerAccount a "
				+ "where e.journalId = j.id and e.accountId = a.id and j.orgId = :orgId and j.postedAt >= :from and j.postedAt < :to "
				+ "order by j.postedAt, j.id, e.id")
		List<Row> rows(UUID orgId, Instant from, Instant to);

		interface Balance {
			String getAccount();

			String getType();

			long getDebit();

			long getCredit();
		}

		@Query("select a.code as account, cast(a.type as string) as type, coalesce(sum(e.debitPaise), 0) as debit, coalesce(sum(e.creditPaise), 0) as credit "
				+ "from LedgerAccount a left join LedgerEntry e on e.accountId = a.id where a.orgId = :orgId group by a.code, a.type order by a.code")
		List<Balance> balances(UUID orgId);
	}
}
