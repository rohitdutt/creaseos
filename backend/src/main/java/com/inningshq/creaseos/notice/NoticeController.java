package com.inningshq.creaseos.notice;

import com.inningshq.creaseos.common.ApiResponse;
import com.inningshq.creaseos.notice.NoticeDtos.NoticeRequest;
import com.inningshq.creaseos.notice.NoticeDtos.NoticeUpdate;
import com.inningshq.creaseos.notice.NoticeDtos.NoticeView;
import com.inningshq.creaseos.player.AgeGroup;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
public class NoticeController {

	private final NoticeService service;

	public NoticeController(NoticeService service) {
		this.service = service;
	}

	@PostMapping("/notices")
	public ResponseEntity<ApiResponse<NoticeView>> publish(@Valid @RequestBody NoticeRequest req, @AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(service.publish(req, UUID.fromString(jwt.getSubject()))));
	}

	@PutMapping("/notices/{id}")
	public ApiResponse<NoticeView> update(@PathVariable UUID id, @Valid @RequestBody NoticeUpdate req, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.update(id, req, UUID.fromString(jwt.getSubject())));
	}

	@GetMapping("/public/notices")
	public ApiResponse<List<NoticeView>> list(@RequestParam UUID orgId, @RequestParam(required = false) NoticeCategory category,
			@RequestParam(required = false) AgeGroup ageGroup, @RequestParam(defaultValue = "false") boolean eventsOnly,
			@RequestParam(defaultValue = "false") boolean includeDescendants, @RequestParam(defaultValue = "50") int limit) {
		return ApiResponse.ok(service.publicList(orgId, category, ageGroup, eventsOnly, includeDescendants, limit));
	}

	@GetMapping(value = "/public/notices/calendar.ics")
	public ResponseEntity<byte[]> calendar(@RequestParam UUID orgId, @RequestParam(required = false) NoticeCategory category,
			@RequestParam(required = false) AgeGroup ageGroup, @RequestParam(defaultValue = "false") boolean includeDescendants) {
		byte[] body = service.calendar(orgId, category, ageGroup, includeDescendants).getBytes(StandardCharsets.UTF_8);
		return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/calendar; charset=UTF-8"))
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"notices.ics\"")
				.header("Cache-Control", "public, max-age=60").body(body);
	}
}
