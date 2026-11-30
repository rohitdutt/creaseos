package com.inningshq.creaseos.player;

import com.inningshq.creaseos.common.ApiResponse;
import com.inningshq.creaseos.player.PlayerDtos.CreatePlayerRequest;
import com.inningshq.creaseos.player.PlayerDtos.DocumentView;
import com.inningshq.creaseos.player.PlayerDtos.KycRequest;
import com.inningshq.creaseos.player.PlayerDtos.PlayerListItem;
import com.inningshq.creaseos.player.PlayerDtos.PlayerView;
import com.inningshq.creaseos.player.PlayerDtos.PresignUploadRequest;
import com.inningshq.creaseos.player.PlayerDtos.PresignUploadResponse;
import com.inningshq.creaseos.player.PlayerDtos.PresignViewResponse;
import com.inningshq.creaseos.player.PlayerDtos.QrVerification;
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
@RequestMapping("/api/v1/players")
public class PlayerController {

	private final PlayerService players;
	private final PlayerDocumentService documents;

	public PlayerController(PlayerService players, PlayerDocumentService documents) {
		this.players = players;
		this.documents = documents;
	}

	@PostMapping
	public ResponseEntity<ApiResponse<PlayerView>> create(@Valid @RequestBody CreatePlayerRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(players.register(req, caller(jwt))));
	}

	@GetMapping
	public ApiResponse<List<PlayerListItem>> list(@RequestParam UUID orgId, @RequestParam(required = false) String q,
			@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(players.listForOrg(orgId, q, caller(jwt)));
	}

	@GetMapping("/{id}")
	public ApiResponse<PlayerView> get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(players.get(id, caller(jwt)));
	}

	@GetMapping("/qr/{qrToken}")
	public ApiResponse<QrVerification> qr(@PathVariable UUID qrToken, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(players.verifyQr(qrToken, caller(jwt)));
	}

	@PostMapping("/{id}/documents/presign-upload")
	public ApiResponse<PresignUploadResponse> presignUpload(@PathVariable UUID id,
			@Valid @RequestBody PresignUploadRequest req, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(documents.presignUpload(id, req, caller(jwt)));
	}

	@GetMapping("/{id}/documents")
	public ApiResponse<List<DocumentView>> documents(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(documents.list(id, caller(jwt)));
	}

	@GetMapping("/{id}/documents/{docId}/presign-view")
	public ApiResponse<PresignViewResponse> presignView(@PathVariable UUID id, @PathVariable UUID docId,
			@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(documents.presignView(id, docId, caller(jwt)));
	}

	@PatchMapping("/{id}/kyc")
	public ApiResponse<PlayerView> kyc(@PathVariable UUID id, @Valid @RequestBody KycRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(players.reviewKyc(id, req, caller(jwt)));
	}

	private static UUID caller(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
