package com.inningshq.creaseos.org;

import com.inningshq.creaseos.common.ApiResponse;
import com.inningshq.creaseos.org.OrgDtos.CreateOrgRequest;
import com.inningshq.creaseos.org.OrgDtos.GrantRoleRequest;
import com.inningshq.creaseos.org.OrgDtos.MembershipView;
import com.inningshq.creaseos.org.OrgDtos.OrgNode;
import com.inningshq.creaseos.org.OrgDtos.ReparentRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orgs")
public class OrgController {

	private final OrgService service;

	public OrgController(OrgService service) {
		this.service = service;
	}

	@PostMapping
	public ResponseEntity<ApiResponse<OrgNode>> create(@Valid @RequestBody CreateOrgRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(service.create(req, caller(jwt))));
	}

	@GetMapping("/tree")
	public ApiResponse<List<OrgNode>> tree(@RequestParam(required = false) UUID rootId, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.tree(caller(jwt), rootId));
	}

	@PatchMapping("/{id}/reparent")
	public ApiResponse<OrgNode> reparent(@PathVariable UUID id, @RequestBody ReparentRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.reparent(id, req.newParentId(), caller(jwt)));
	}

	@PostMapping("/{id}/memberships")
	public ResponseEntity<ApiResponse<MembershipView>> grant(@PathVariable UUID id,
			@Valid @RequestBody GrantRoleRequest req, @AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ApiResponse.ok(service.grant(id, req.userId(), req.role(), caller(jwt))));
	}

	@GetMapping("/{id}/memberships")
	public ApiResponse<List<MembershipView>> memberships(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.listMemberships(id, caller(jwt)));
	}

	@DeleteMapping("/{id}/memberships/{membershipId}")
	public ResponseEntity<Void> revoke(@PathVariable UUID id, @PathVariable UUID membershipId,
			@AuthenticationPrincipal Jwt jwt) {
		service.revoke(id, membershipId, caller(jwt));
		return ResponseEntity.noContent().build();
	}

	private static UUID caller(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
