package com.inningshq.creaseos.org;

import com.inningshq.creaseos.security.MembershipStatus;
import com.inningshq.creaseos.security.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class OrgDtos {

	private OrgDtos() {
	}

	public record CreateOrgRequest(
			@NotBlank @Pattern(regexp = "^[a-z0-9_]{2,64}$", message = "lowercase letters, digits and underscore, 2-64 chars") String code,
			@NotBlank @Size(max = 200) String name,
			@NotNull OrgType orgType,
			UUID parentOrgId,
			@NotBlank @Size(max = 100) String city,
			@Size(max = 100) String district,
			@Size(max = 100) String registrationNo) {
	}

	public record ReparentRequest(UUID newParentId) {
	}

	public record OrgNode(UUID id, String code, String name, OrgType orgType, UUID parentOrgId, String orgPath,
			String city, OrgStatus status, List<OrgNode> children) {

		public static OrgNode of(Organization o) {
			return new OrgNode(o.getId(), o.getCode(), o.getName(), o.getOrgType(), o.getParentOrgId(), o.getOrgPath(),
					o.getCity(), o.getStatus(), new ArrayList<>());
		}
	}

	public record GrantRoleRequest(@NotNull UUID userId, @NotNull Role role) {
	}

	public record MembershipView(UUID id, UUID userId, UUID orgId, Role role, MembershipStatus status,
			Instant createdAt) {
	}
}
