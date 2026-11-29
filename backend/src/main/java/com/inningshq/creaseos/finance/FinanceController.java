package com.inningshq.creaseos.finance;

import com.inningshq.creaseos.common.ApiResponse;
import com.inningshq.creaseos.finance.FinanceDtos.*;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class FinanceController {

	private final FinanceService service;

	public FinanceController(FinanceService service) {
		this.service = service;
	}

	@PostMapping("/finance/orders")
	public ResponseEntity<ApiResponse<OrderView>> order(@RequestHeader("Idempotency-Key") String key,
			@Valid @RequestBody OrderRequest req, @AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(service.createOrder(caller(jwt), key, req)));
	}

	@GetMapping("/finance/settings/{orgId}")
	public ApiResponse<SettingsView> settings(@PathVariable UUID orgId, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.getSettings(orgId, caller(jwt)));
	}

	@PutMapping("/finance/settings/{orgId}")
	public ApiResponse<SettingsView> putSettings(@PathVariable UUID orgId, @Valid @RequestBody SettingsRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.putSettings(orgId, req, caller(jwt)));
	}

	@PutMapping("/finance/fees")
	public ResponseEntity<Void> putFee(@Valid @RequestBody FeeRequest req, @AuthenticationPrincipal Jwt jwt) {
		service.putFee(req, caller(jwt));
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/tournaments/{id}/honorarium-rates")
	public ResponseEntity<Void> putRates(@PathVariable UUID id, @Valid @RequestBody RatesRequest req, @AuthenticationPrincipal Jwt jwt) {
		service.putRates(id, req, caller(jwt));
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/finance/tax-profile")
	public ResponseEntity<Void> taxProfile(@Valid @RequestBody TaxProfileRequest req, @AuthenticationPrincipal Jwt jwt) {
		service.putTaxProfile(caller(jwt), req);
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/finance/honorariums/calculate/{matchId}")
	public ApiResponse<HonorariumResult> calculate(@PathVariable UUID matchId, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.calculateHonorariums(matchId, caller(jwt)));
	}

	@PostMapping("/finance/honorariums/{txnId}/pay")
	public ApiResponse<HonorariumLine> pay(@PathVariable UUID txnId, @Valid @RequestBody PayoutRequest req, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.payHonorarium(txnId, req, caller(jwt)));
	}

	@PostMapping("/finance/transactions/{txnId}/refund")
	public ApiResponse<String> refund(@PathVariable UUID txnId, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.refund(txnId, caller(jwt)));
	}

	@PostMapping("/finance/settlements")
	public ApiResponse<JournalView> settlement(@RequestParam UUID orgId, @Valid @RequestBody SettlementRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.settlement(orgId, req, caller(jwt)));
	}

	@GetMapping("/finance/ledger/balances")
	public ApiResponse<Balances> balances(@RequestParam UUID orgId, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.balances(orgId, caller(jwt)));
	}

	@GetMapping(value = "/finance/ledger/export.csv", produces = "text/csv")
	public ResponseEntity<byte[]> export(@RequestParam UUID orgId, @RequestParam(required = false) Instant from,
			@RequestParam(required = false) Instant to, @AuthenticationPrincipal Jwt jwt) {
		Instant f = from == null ? Instant.parse("2000-01-01T00:00:00Z") : from;
		Instant t = to == null ? Instant.now().plusSeconds(60) : to;
		byte[] body = service.exportCsv(orgId, f, t, caller(jwt)).getBytes(StandardCharsets.UTF_8);
		return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ledger.csv\"").body(body);
	}

	private static UUID caller(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
