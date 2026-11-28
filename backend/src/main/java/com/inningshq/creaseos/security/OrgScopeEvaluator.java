package com.inningshq.creaseos.security;

import com.inningshq.creaseos.common.ApiException;
import jakarta.persistence.EntityManager;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Hierarchical RBAC. A membership held at org A applies to org B when A is an ancestor of B or B itself
 * (an org_closure row exists). ORG_ADMIN and SUPER_ADMIN apply to the whole subtree; CLUB_MANAGER and
 * SCHOOL_COORDINATOR apply to their own institution only (closure depth 0).
 */
@Component
public class OrgScopeEvaluator {

	public static final Set<Role> ADMIN_ROLES = EnumSet.of(Role.ORG_ADMIN, Role.SUPER_ADMIN);
	public static final Set<Role> INSTITUTION_ROLES = EnumSet.of(Role.CLUB_MANAGER, Role.SCHOOL_COORDINATOR);

	private final EntityManager em;

	public OrgScopeEvaluator(EntityManager em) {
		this.em = em;
	}

	/** ORG_ADMIN or SUPER_ADMIN at the target org or any ancestor. */
	public boolean canAdminister(UUID userId, UUID targetOrgId) {
		return has(userId, targetOrgId, ADMIN_ROLES, Set.of());
	}

	/** Administrators over the target, or the club manager / school coordinator of exactly that institution. */
	public boolean canManageInstitution(UUID userId, UUID targetOrgId) {
		return has(userId, targetOrgId, ADMIN_ROLES, INSTITUTION_ROLES);
	}

	/** Selectors (and administrators) may pick players into division or state representative squads. */
	public boolean canSelect(UUID userId, UUID targetOrgId) {
		return has(userId, targetOrgId, EnumSet.of(Role.ORG_ADMIN, Role.SUPER_ADMIN, Role.SELECTOR), Set.of());
	}

	/** Any active membership at the target org or an ancestor. */
	public boolean canView(UUID userId, UUID targetOrgId) {
		return has(userId, targetOrgId, EnumSet.allOf(Role.class), Set.of());
	}

	public boolean hasRoleInSubtree(UUID userId, UUID targetOrgId, Role role) {
		return has(userId, targetOrgId, EnumSet.of(role), Set.of());
	}

	/** SUPER_ADMIN at any org: allowed to create top-level organizations. */
	public boolean isSuperAdminAnywhere(UUID userId) {
		Number n = (Number) em.createNativeQuery("SELECT COUNT(*) FROM org_memberships "
				+ "WHERE user_id = :u AND role = 'SUPER_ADMIN' AND status = 'ACTIVE'")
				.setParameter("u", userId).getSingleResult();
		return n.longValue() > 0;
	}

	public void requireAdminister(UUID userId, UUID targetOrgId) {
		if (!canAdminister(userId, targetOrgId)) {
			throw forbidden();
		}
	}

	public void requireManageInstitution(UUID userId, UUID targetOrgId) {
		if (!canManageInstitution(userId, targetOrgId)) {
			throw forbidden();
		}
	}

	public static ApiException forbidden() {
		return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have access to this organization");
	}

	/** Orgs where the user holds a membership and that are not below another org where they also hold one. */
	@SuppressWarnings("unchecked")
	public List<UUID> topScopeOrgIds(UUID userId) {
		List<Object> rows = em.createNativeQuery("SELECT DISTINCT m.org_id FROM org_memberships m "
				+ "WHERE m.user_id = :u AND m.status = 'ACTIVE' AND NOT EXISTS ("
				+ "SELECT 1 FROM org_memberships m2 JOIN org_closure c ON c.ancestor_id = m2.org_id "
				+ "AND c.descendant_id = m.org_id AND c.depth > 0 "
				+ "WHERE m2.user_id = :u AND m2.status = 'ACTIVE')")
				.setParameter("u", userId).getResultList();
		return rows.stream().map(OrgScopeEvaluator::toUuid).collect(Collectors.toList());
	}

	private boolean has(UUID userId, UUID targetOrgId, Set<Role> subtreeRoles, Set<Role> exactRoles) {
		Number n = (Number) em.createNativeQuery("SELECT COUNT(*) FROM org_memberships m "
				+ "JOIN org_closure c ON c.ancestor_id = m.org_id "
				+ "WHERE m.user_id = :u AND m.status = 'ACTIVE' AND c.descendant_id = :t "
				+ "AND (m.role IN (:subtree) OR (m.role IN (:exact) AND c.depth = 0))")
				.setParameter("u", userId).setParameter("t", targetOrgId)
				.setParameter("subtree", names(subtreeRoles)).setParameter("exact", names(exactRoles))
				.getSingleResult();
		return n.longValue() > 0;
	}

	private static List<String> names(Set<Role> roles) {
		return roles.isEmpty() ? List.of("-") : roles.stream().map(Enum::name).toList();
	}

	private static UUID toUuid(Object o) {
		if (o instanceof UUID u) {
			return u;
		}
		java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap((byte[]) o);
		return new UUID(bb.getLong(), bb.getLong());
	}
}
