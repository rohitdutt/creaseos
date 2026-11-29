package com.inningshq.creaseos.finance;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.UUID;

public final class FinanceDtos {

	private FinanceDtos() {
	}

	public record OrderRequest(@NotNull UUID orgId, @NotNull TxnType txnType, UUID tournamentId,
			@Min(100) @Max(1_000_000_000L) Long amountPaise) {
	}

	public record OrderView(UUID transactionId, String razorpayOrderId, String razorpayKeyId, long basePaise, long gstPaise,
			long amountPaise, String currency, TxnStatus status) {
	}

	public record SettingsRequest(@Min(0) @Max(10000) Integer gstRateBps, Boolean gstInclusive,
			@Min(0) @Max(10000) Integer tdsRateBps, @Min(0) @Max(10000) Integer tdsNoPanRateBps,
			@Min(0) Long tdsThresholdPaise) {
	}

	public record SettingsView(UUID orgId, int gstRateBps, boolean gstInclusive, int tdsRateBps, int tdsNoPanRateBps,
			long tdsThresholdPaise) {
	}

	public record FeeRequest(@NotNull UUID orgId, @NotNull TxnType txnType, UUID tournamentId,
			@NotNull @Min(100) @Max(1_000_000_000L) Long amountPaise) {
	}

	public record RateInput(@NotNull @Pattern(regexp = "SCORER|UMPIRE|MATCH_REFEREE") String role,
			@NotNull @Min(100) @Max(100_000_000L) Long amountPaise) {
	}

	public record RatesRequest(@NotEmpty List<@Valid @NotNull RateInput> rates) {
	}

	public record SettlementRequest(@NotNull @Min(1) Long grossPaise, @NotNull @Min(0) Long feePaise,
			@NotNull @Pattern(regexp = "[A-Za-z0-9_.:-]{3,64}") String reference) {
	}

	public record PayoutRequest(@NotNull @Pattern(regexp = "[A-Za-z0-9_.:-]{3,64}") String reference) {
	}

	public record TaxProfileRequest(@NotNull @Pattern(regexp = "[A-Z]{5}[0-9]{4}[A-Z]", message = "must be a valid PAN") String pan) {
	}

	public record HonorariumLine(UUID transactionId, UUID payeeUserId, String role, long grossPaise, long tdsPaise,
			long netPaise, boolean created, TxnStatus status) {
	}

	public record HonorariumResult(List<HonorariumLine> lines, List<String> skipped) {
	}

	public record JournalView(UUID journalId, String kind) {
	}

	public record BalanceRow(String account, String type, long debitPaise, long creditPaise) {
	}

	public record Balances(List<BalanceRow> accounts, long totalDebitPaise, long totalCreditPaise) {
	}
}
