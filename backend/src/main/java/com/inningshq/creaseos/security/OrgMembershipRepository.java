package com.inningshq.creaseos.security;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrgMembershipRepository extends JpaRepository<OrgMembership, UUID> {

	boolean existsByUserIdAndRole(UUID userId, Role role);

	List<OrgMembership> findByUserIdAndStatus(UUID userId, MembershipStatus status);

	List<OrgMembership> findByOrgIdOrderByCreatedAtAsc(UUID orgId);

	Optional<OrgMembership> findByUserIdAndOrgIdAndRole(UUID userId, UUID orgId, Role role);

	List<OrgMembership> findByUserIdAndRoleAndStatus(UUID userId, Role role, MembershipStatus status);

	boolean existsByRoleAndStatus(Role role, MembershipStatus status);

	Optional<OrgMembership> findByIdAndOrgId(UUID id, UUID orgId);
}
