package com.inningshq.creaseos.outbox;

import com.inningshq.creaseos.common.ApiResponse;
import com.inningshq.creaseos.scoring.OutboxEvent;
import com.inningshq.creaseos.scoring.ScoringRepositories.OutboxRepository;
import com.inningshq.creaseos.security.PlatformAdmins;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Dead-letter inspection for platform administrators. */
@RestController
@RequestMapping("/api/v1/admin/outbox")
public class OutboxAdminController {

	public record EventView(UUID id, String aggregateType, UUID aggregateId, String eventType, String status, int retryCount,
			Instant nextAttemptAt, String lastError, Instant createdAt) {
	}

	private final OutboxRepository repo;
	private final OutboxProcessor processor;
	private final PlatformAdmins platformAdmins;

	public OutboxAdminController(OutboxRepository repo, OutboxProcessor processor, PlatformAdmins platformAdmins) {
		this.repo = repo;
		this.processor = processor;
		this.platformAdmins = platformAdmins;
	}

	@GetMapping
	public ApiResponse<List<EventView>> list(@RequestParam(defaultValue = "FAILED_DLQ") String status,
			@RequestParam(defaultValue = "50") int limit, @AuthenticationPrincipal Jwt jwt) {
		require(jwt);
		return ApiResponse.ok(repo.findByStatusOrderByCreatedAtDesc(status, PageRequest.of(0, Math.max(1, Math.min(limit, 200)))).stream()
				.map(e -> new EventView(e.getId(), e.getAggregateType(), e.getAggregateId(), e.getEventType(), e.getStatus(),
						e.getRetryCount(), e.getNextAttemptAt(), e.getLastError(), e.getCreatedAt())).toList());
	}

	@PostMapping("/{id}/retry")
	public ApiResponse<Boolean> retry(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		require(jwt);
		return ApiResponse.ok(processor.retry(id));
	}

	private void require(Jwt jwt) {
		platformAdmins.require(UUID.fromString(jwt.getSubject()));
	}
}
