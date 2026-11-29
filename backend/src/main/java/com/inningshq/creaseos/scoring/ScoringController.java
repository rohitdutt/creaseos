package com.inningshq.creaseos.scoring;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.common.ApiResponse;
import com.inningshq.creaseos.scoring.ScoringDtos.BatchRequest;
import com.inningshq.creaseos.scoring.ScoringDtos.BatchResult;
import com.inningshq.creaseos.scoring.ScoringDtos.TossRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1")
public class ScoringController {

	private final ScoringService service;
	private final SseHub hub;

	public ScoringController(ScoringService service, SseHub hub) {
		this.service = service;
		this.hub = hub;
	}

	@PostMapping("/matches/{id}/toss")
	public ResponseEntity<Void> toss(@PathVariable UUID id, @Valid @RequestBody TossRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		service.recordToss(id, req, UUID.fromString(jwt.getSubject()));
		return ResponseEntity.noContent().build();
	}

	/** Offline sync endpoint: safe to retry, the same batch twice changes nothing. */
	@PostMapping("/matches/{id}/events")
	public ApiResponse<BatchResult> events(@PathVariable UUID id, @Valid @RequestBody BatchRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.ingest(id, req, UUID.fromString(jwt.getSubject())));
	}

	@GetMapping(value = "/public/matches/{id}/scorecard", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<String> scorecard(@PathVariable UUID id) {
		return ResponseEntity.ok().header("Cache-Control", "public, max-age=2")
				.body("{\"success\":true,\"data\":" + service.publicScorecardJson(id) + "}");
	}

	/** Server-sent events: the current card on connect, then one event per scoring batch. */
	@GetMapping(value = "/public/matches/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter stream(@PathVariable UUID id) {
		String current = service.publicScorecardJson(id);
		SseEmitter emitter = hub.subscribe(id, current);
		if (emitter == null) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STREAM_CAPACITY", "Too many live viewers, try again shortly");
		}
		return emitter;
	}
}
