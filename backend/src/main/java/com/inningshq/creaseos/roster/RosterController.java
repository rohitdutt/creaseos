package com.inningshq.creaseos.roster;

import com.inningshq.creaseos.common.ApiResponse;
import com.inningshq.creaseos.player.AgeGroup;
import com.inningshq.creaseos.roster.RosterService.RosterView;
import com.inningshq.creaseos.roster.RosterService.SubmitRosterRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/rosters")
public class RosterController {

	private final RosterService service;

	public RosterController(RosterService service) {
		this.service = service;
	}

	@PostMapping("/submit")
	public ResponseEntity<ApiResponse<RosterView>> submit(@Valid @RequestBody SubmitRosterRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(service.submit(req, caller(jwt))));
	}

	@GetMapping
	public ApiResponse<List<RosterView>> list(@RequestParam UUID orgId, @RequestParam(required = false) UUID seasonId,
			@RequestParam(required = false) AffiliationTier affiliationTier,
			@RequestParam(required = false) AgeGroup ageGroup, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.list(orgId, seasonId, affiliationTier, ageGroup, caller(jwt)));
	}

	@PatchMapping("/{id}/approve")
	public ApiResponse<RosterView> approve(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.approve(id, caller(jwt)));
	}

	@PatchMapping("/{id}/reject")
	public ApiResponse<RosterView> reject(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.reject(id, caller(jwt)));
	}

	private static UUID caller(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
