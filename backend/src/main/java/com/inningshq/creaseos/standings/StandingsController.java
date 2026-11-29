package com.inningshq.creaseos.standings;

import com.inningshq.creaseos.common.ApiResponse;
import com.inningshq.creaseos.standings.StandingsService.LockRequest;
import com.inningshq.creaseos.standings.StandingsService.LockView;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class StandingsController {

	private final StandingsService service;

	public StandingsController(StandingsService service) {
		this.service = service;
	}

	/** Makes the result official and writes the points. Body is optional: {"noResult":true,"reason":"rain"}. */
	@PostMapping("/matches/{id}/lock")
	public ApiResponse<LockView> lock(@PathVariable UUID id, @RequestBody(required = false) LockRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.lock(id, req, UUID.fromString(jwt.getSubject())));
	}

	@GetMapping("/public/tournaments/{id}/standings")
	public ResponseEntity<ApiResponse<List<StandingsCalculator.Row>>> standings(@PathVariable UUID id) {
		return ResponseEntity.ok().header("Cache-Control", "public, max-age=5").body(ApiResponse.ok(service.standings(id)));
	}
}
