package com.inningshq.creaseos.player;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.security.MembershipStatus;
import com.inningshq.creaseos.security.OrgMembership;
import com.inningshq.creaseos.security.OrgMembershipRepository;
import com.inningshq.creaseos.security.OrgScopeEvaluator;
import com.inningshq.creaseos.security.Role;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Who may touch a player. A player belongs to every organization where their user holds an active PLAYER
 * membership (the registering institution, plus any club, division or state side that approved a roster row).
 * Access is the hierarchical rule from {@link OrgScopeEvaluator} applied to any of those organizations.
 */
@Component
public class PlayerAccess {

	private final PlayerRepository players;
	private final OrgMembershipRepository memberships;
	private final OrgScopeEvaluator scope;

	public PlayerAccess(PlayerRepository players, OrgMembershipRepository memberships, OrgScopeEvaluator scope) {
		this.players = players;
		this.memberships = memberships;
		this.scope = scope;
	}

	public Player load(UUID playerId) {
		return players.findById(playerId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Player not found"));
	}

	/** Resolves a player by the human-readable code (case-insensitive); 404 if no such player. */
	public Player loadByCode(String playerCode) {
		return players.findByPlayerCodeIgnoreCase(playerCode.trim())
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "No player with code " + playerCode.trim()));
	}

	public List<UUID> orgIds(Player p) {
		return memberships.findByUserIdAndRoleAndStatus(p.getUserId(), Role.PLAYER, MembershipStatus.ACTIVE).stream()
				.map(OrgMembership::getOrgId).toList();
	}

	public boolean isSelf(UUID callerId, Player p) {
		return p.getUserId().equals(callerId);
	}

	/** Administrators over a player's org, or the club manager / school coordinator of exactly that org. */
	public boolean canManage(UUID callerId, Player p) {
		return orgIds(p).stream().anyMatch(o -> scope.canManageInstitution(callerId, o));
	}

	public boolean canAdminister(UUID callerId, Player p) {
		return orgIds(p).stream().anyMatch(o -> scope.canAdminister(callerId, o));
	}

	public boolean canView(UUID callerId, Player p) {
		return orgIds(p).stream().anyMatch(o -> scope.canView(callerId, o));
	}

	public void requireManageOrSelf(UUID callerId, Player p) {
		if (!isSelf(callerId, p) && !canManage(callerId, p)) {
			throw OrgScopeEvaluator.forbidden();
		}
	}
}
