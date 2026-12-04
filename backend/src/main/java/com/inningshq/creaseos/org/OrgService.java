package com.inningshq.creaseos.org;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.org.OrgDtos.CreateOrgRequest;
import com.inningshq.creaseos.org.OrgDtos.MembershipView;
import com.inningshq.creaseos.org.OrgDtos.OrgNode;
import com.inningshq.creaseos.security.MembershipStatus;
import com.inningshq.creaseos.security.OrgMembership;
import com.inningshq.creaseos.security.OrgMembershipRepository;
import com.inningshq.creaseos.security.OrgScopeEvaluator;
import com.inningshq.creaseos.security.PlatformAdmins;
import com.inningshq.creaseos.security.Role;
import com.inningshq.creaseos.user.UserRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrgService {

	private final OrgRepository orgs;
	private final OrgClosureRepository closure;
	private final OrgMembershipRepository memberships;
	private final UserRepository users;
	private final OrgScopeEvaluator scope;
	private final PlatformAdmins platformAdmins;

	public OrgService(OrgRepository orgs, OrgClosureRepository closure, OrgMembershipRepository memberships,
			UserRepository users, OrgScopeEvaluator scope, PlatformAdmins platformAdmins) {
		this.orgs = orgs;
		this.closure = closure;
		this.memberships = memberships;
		this.users = users;
		this.scope = scope;
		this.platformAdmins = platformAdmins;
	}

	/** Creates an org below an org the caller administers; top-level orgs need a platform administrator. */
	@Transactional
	public OrgNode create(CreateOrgRequest req, UUID callerId) {
		if (req.parentOrgId() == null) {
			platformAdmins.require(callerId);
		} else {
			scope.requireAdminister(callerId, req.parentOrgId());
		}
		return createUnchecked(req);
	}

	/** No authorization: for trusted callers only (seed data, tests). */
	@Transactional
	public OrgNode createUnchecked(CreateOrgRequest req) {
		if (orgs.existsByCode(req.code())) {
			throw new ApiException(HttpStatus.CONFLICT, "ORG_CODE_TAKEN", "Organization code already exists");
		}
		String path = req.code();
		if (req.parentOrgId() != null) {
			Organization parent = orgs.findById(req.parentOrgId()).orElseThrow(() -> notFound("Parent organization"));
			if (parent.getOrgType().isInstitution()) {
				throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_PARENT",
						"A " + parent.getOrgType() + " cannot have child organizations");
			}
			path = parent.getOrgPath() + "." + req.code();
		}
		Organization o = new Organization();
		o.setCode(req.code());
		o.setName(req.name());
		o.setOrgType(req.orgType());
		o.setParentOrgId(req.parentOrgId());
		o.setOrgPath(path);
		o.setCity(req.city());
		o.setDistrict(req.district());
		o.setRegistrationNo(req.registrationNo());
		o = orgs.saveAndFlush(o);
		closure.insertForNewOrg(o.getId(), req.parentOrgId());
		return OrgNode.of(o);
	}

	/** Forest of the orgs the caller belongs to (or the subtree below {@code rootId}), nested by parent. */
	@Transactional(readOnly = true)
	public List<OrgNode> tree(UUID callerId, UUID rootId) {
		List<UUID> roots;
		if (rootId != null) {
			if (!scope.canView(callerId, rootId)) {
				throw OrgScopeEvaluator.forbidden();
			}
			roots = List.of(rootId);
		} else {
			roots = scope.topScopeOrgIds(callerId);
		}
		if (roots.isEmpty()) {
			return List.of();
		}
		Map<UUID, OrgNode> byId = new HashMap<>();
		List<Organization> all = orgs.findSubtrees(roots);
		all.forEach(o -> byId.put(o.getId(), OrgNode.of(o)));
		List<OrgNode> top = new ArrayList<>();
		for (UUID r : roots) {
			OrgNode n = byId.get(r);
			if (n != null) {
				top.add(n);
			}
		}
		all.stream().sorted((a, b) -> a.getOrgPath().compareTo(b.getOrgPath())).forEach(o -> {
			OrgNode parent = o.getParentOrgId() == null ? null : byId.get(o.getParentOrgId());
			if (parent != null) {
				parent.children().add(byId.get(o.getId()));
			}
		});
		return top;
	}

	/**
	 * Moves an org (with its whole subtree) under a new parent, or makes it top-level when newParentId is null.
	 * Updates parent_org_id, org_closure and org_path for the subtree atomically.
	 */
	@Transactional
	public OrgNode reparent(UUID orgId, UUID newParentId, UUID callerId) {
		scope.requireAdminister(callerId, orgId);
		if (newParentId == null) {
			platformAdmins.require(callerId);
		} else {
			scope.requireAdminister(callerId, newParentId);
		}
		if (orgId.equals(newParentId)) {
			throw new ApiException(HttpStatus.CONFLICT, "ORG_CYCLE", "An organization cannot be its own parent");
		}
		// Lock first so the checks below read current data, then validate.
		closure.lockOrgs(orgId, newParentId);
		Organization org = orgs.findById(orgId).orElseThrow(() -> notFound("Organization"));
		Organization newParent = null;
		if (newParentId != null) {
			newParent = orgs.findById(newParentId).orElseThrow(() -> notFound("Parent organization"));
			if (newParent.getOrgType().isInstitution()) {
				throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_PARENT",
						"A " + newParent.getOrgType() + " cannot have child organizations");
			}
			if (closure.isSelfOrDescendantForUpdate(orgId, newParentId)) {
				throw new ApiException(HttpStatus.CONFLICT, "ORG_CYCLE",
						"The new parent is inside the organization being moved");
			}
		}
		String oldPath = org.getOrgPath();
		String newPath = newParent == null ? org.getCode() : newParent.getOrgPath() + "." + org.getCode();
		closure.detachSubtree(orgId);
		if (newParentId != null) {
			closure.attachSubtree(orgId, newParentId);
		}
		closure.rewritePaths(orgId, oldPath, newPath);
		closure.setParent(orgId, newParentId);
		closure.flushAndClear();
		return OrgNode.of(orgs.findById(orgId).orElseThrow());
	}

	@Transactional
	public MembershipView grant(UUID orgId, UUID userId, Role role, UUID callerId) {
		orgs.findById(orgId).orElseThrow(() -> notFound("Organization"));
		scope.requireAdminister(callerId, orgId);
		if (role == Role.SUPER_ADMIN && !scope.hasRoleInSubtree(callerId, orgId, Role.SUPER_ADMIN)) {
			throw OrgScopeEvaluator.forbidden();
		}
		users.findById(userId).orElseThrow(() -> notFound("User"));
		OrgMembership m = memberships.findByUserIdAndOrgIdAndRole(userId, orgId, role).orElseGet(() -> {
			OrgMembership n = new OrgMembership();
			n.setUserId(userId);
			n.setOrgId(orgId);
			n.setRole(role);
			return n;
		});
		m.setStatus(MembershipStatus.ACTIVE);
		m.setAssignedBy(callerId);
		return view(memberships.saveAndFlush(m));
	}

	@Transactional(readOnly = true)
	public List<MembershipView> listMemberships(UUID orgId, UUID callerId) {
		orgs.findById(orgId).orElseThrow(() -> notFound("Organization"));
		scope.requireManageInstitution(callerId, orgId);
		return memberships.findByOrgIdOrderByCreatedAtAsc(orgId).stream().map(OrgService::view).toList();
	}

	@Transactional
	public void revoke(UUID orgId, UUID membershipId, UUID callerId) {
		scope.requireAdminister(callerId, orgId);
		OrgMembership m = memberships.findByIdAndOrgId(membershipId, orgId).orElseThrow(() -> notFound("Membership"));
		if (m.getRole() == Role.SUPER_ADMIN && !scope.hasRoleInSubtree(callerId, orgId, Role.SUPER_ADMIN)) {
			throw OrgScopeEvaluator.forbidden();
		}
		m.setStatus(MembershipStatus.REVOKED);
		memberships.save(m);
	}

	private static MembershipView view(OrgMembership m) {
		return new MembershipView(m.getId(), m.getUserId(), m.getOrgId(), m.getRole(), m.getStatus(), m.getCreatedAt());
	}

	private static ApiException notFound(String what) {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found");
	}
}
