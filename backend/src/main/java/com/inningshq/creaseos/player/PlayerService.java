package com.inningshq.creaseos.player;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.player.PlayerDtos.CreatePlayerRequest;
import com.inningshq.creaseos.player.PlayerDtos.KycRequest;
import com.inningshq.creaseos.player.PlayerDtos.PlayerView;
import com.inningshq.creaseos.player.PlayerDtos.QrVerification;
import com.inningshq.creaseos.security.OrgMembership;
import com.inningshq.creaseos.security.OrgMembershipRepository;
import com.inningshq.creaseos.security.OrgScopeEvaluator;
import com.inningshq.creaseos.security.Role;
import com.inningshq.creaseos.storage.ObjectStorage;
import com.inningshq.creaseos.user.User;
import com.inningshq.creaseos.user.UserRepository;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlayerService {

	private final PlayerRepository players;
	private final PlayerDocumentRepository docs;
	private final UserRepository users;
	private final OrgRepository orgs;
	private final OrgMembershipRepository memberships;
	private final OrgScopeEvaluator scope;
	private final PlayerAccess access;
	private final AadhaarHasher hasher;
	private final PlayerCodeGenerator codes;
	private final ObjectStorage storage;

	public PlayerService(PlayerRepository players, PlayerDocumentRepository docs, UserRepository users,
			OrgRepository orgs, OrgMembershipRepository memberships, OrgScopeEvaluator scope, PlayerAccess access,
			AadhaarHasher hasher, PlayerCodeGenerator codes, ObjectStorage storage) {
		this.players = players;
		this.docs = docs;
		this.users = users;
		this.orgs = orgs;
		this.memberships = memberships;
		this.scope = scope;
		this.access = access;
		this.hasher = hasher;
		this.codes = codes;
		this.storage = storage;
	}

	/** Registers a player (and their login-less user account) for an institution the caller manages. */
	@Transactional
	public PlayerView register(CreatePlayerRequest req, UUID callerId) {
		if (!orgs.existsById(req.orgId())) {
			throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Organization not found");
		}
		scope.requireManageInstitution(callerId, req.orgId());
		String email = req.email() == null || req.email().isBlank() ? null : req.email().trim().toLowerCase();
		if (users.existsByPhone(req.phone()) || (email != null && users.existsByEmail(email))) {
			throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_EXISTS", "An account with this phone or email already exists");
		}
		String hmac = null;
		String last4 = null;
		if (req.aadhaar() != null) {
			hmac = hasher.hash(req.aadhaar());
			if (players.existsByAadhaarHmac(hmac)) {
				throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_PLAYER",
						"A player with this Aadhaar is already registered");
			}
			last4 = req.aadhaar().substring(8);
		}
		User u = new User();
		u.setPhone(req.phone());
		u.setEmail(email);
		u.setFullName(req.fullName().trim());
		u = users.saveAndFlush(u);

		Player p = new Player();
		p.setUserId(u.getId());
		p.setPlayerCode(codes.next());
		p.setQrToken(UUID.randomUUID());
		p.setDateOfBirth(req.dateOfBirth());
		p.setGender(req.gender());
		p.setBattingStyle(req.battingStyle());
		p.setBowlingStyle(req.bowlingStyle());
		p.setWicketKeeper(Boolean.TRUE.equals(req.wicketKeeper()));
		p.setAadhaarHmac(hmac);
		p.setAadhaarLast4(last4);
		p = players.saveAndFlush(p);
		addPlayerMembership(u.getId(), req.orgId(), callerId);
		return view(p, u);
	}

	/** Players of one organisation, for pickers. Visible to anyone whose scope covers the org; optional name/code filter. */
	@Transactional(readOnly = true)
	public List<PlayerDtos.PlayerListItem> listForOrg(UUID orgId, String q, UUID callerId) {
		if (!orgs.existsById(orgId)) {
			throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Organization not found");
		}
		if (!scope.canView(callerId, orgId)) {
			throw OrgScopeEvaluator.forbidden();
		}
		List<java.util.UUID> userIds = memberships.findByOrgIdOrderByCreatedAtAsc(orgId).stream()
				.filter(m -> m.getRole() == Role.PLAYER && m.getStatus() == com.inningshq.creaseos.security.MembershipStatus.ACTIVE)
				.map(OrgMembership::getUserId).distinct().toList();
		if (userIds.isEmpty()) {
			return List.of();
		}
		java.util.Map<UUID, User> byId = new java.util.HashMap<>();
		users.findAllById(userIds).forEach(u -> byId.put(u.getId(), u));
		String needle = q == null ? "" : q.trim().toLowerCase();
		return players.findByUserIdIn(userIds).stream()
				.map(p -> new PlayerDtos.PlayerListItem(p.getId(), p.getPlayerCode(), byId.get(p.getUserId()).getFullName(),
						p.getDateOfBirth(), p.getGender(), p.getKycStatus()))
				.filter(i -> needle.isEmpty() || i.fullName().toLowerCase().contains(needle)
						|| i.playerCode().toLowerCase().contains(needle))
				.sorted(java.util.Comparator.comparing(PlayerDtos.PlayerListItem::fullName, String.CASE_INSENSITIVE_ORDER))
				.toList();
	}

	@Transactional(readOnly = true)
	public PlayerView get(UUID playerId, UUID callerId) {
		Player p = access.load(playerId);
		access.requireManageOrSelf(callerId, p);
		return view(p, users.findById(p.getUserId()).orElseThrow());
	}

	/** Ground-side check by QR token: any member whose scope covers one of the player's organizations. */
	@Transactional(readOnly = true)
	public QrVerification verifyQr(UUID qrToken, UUID callerId) {
		Player p = players.findByQrToken(qrToken)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Player not found"));
		if (!access.isSelf(callerId, p) && !access.canView(callerId, p)) {
			throw OrgScopeEvaluator.forbidden();
		}
		User u = users.findById(p.getUserId()).orElseThrow();
		return new QrVerification(p.getPlayerCode(), u.getFullName(), p.getKycStatus(), p.getGender(), p.isWicketKeeper());
	}

	@Transactional
	public PlayerView reviewKyc(UUID playerId, KycRequest req, UUID callerId) {
		Player p = access.load(playerId);
		KycStatus from = p.getKycStatus();
		switch (req.action()) {
			case SUBMIT_FOR_REVIEW -> {
				access.requireManageOrSelf(callerId, p);
				requireFrom(from, EnumSet.of(KycStatus.PENDING, KycStatus.REJECTED, KycStatus.BASIC_VERIFIED));
				p.setKycStatus(KycStatus.UNDER_REVIEW);
			}
			case APPROVE_BASIC -> {
				requireManage(callerId, p);
				requireFrom(from, EnumSet.of(KycStatus.PENDING, KycStatus.UNDER_REVIEW, KycStatus.REJECTED));
				List<PlayerDocument> found = presentDocs(p, EnumSet.of(DocType.SCHOOL_ID_CARD, DocType.SCHOOL_BONAFIDE));
				if (found.isEmpty()) {
					throw unmet("A school ID card or bonafide certificate must be uploaded first");
				}
				p.setKycStatus(KycStatus.BASIC_VERIFIED);
				review(p, callerId, null);
				found.forEach(d -> d.setVerified(true));
				docs.saveAll(found);
			}
			case APPROVE_STRICT -> {
				if (!access.canAdminister(callerId, p)) {
					throw OrgScopeEvaluator.forbidden();
				}
				requireFrom(from, EnumSet.of(KycStatus.PENDING, KycStatus.BASIC_VERIFIED, KycStatus.UNDER_REVIEW,
						KycStatus.REJECTED));
				if (p.getAadhaarHmac() == null) {
					throw unmet("Aadhaar number must be on record");
				}
				List<PlayerDocument> found = presentDocs(p, EnumSet.of(DocType.AADHAAR, DocType.BIRTH_CERT));
				if (found.isEmpty()) {
					throw unmet("An Aadhaar or birth certificate document must be uploaded first");
				}
				p.setKycStatus(KycStatus.VERIFIED);
				review(p, callerId, null);
				found.forEach(d -> d.setVerified(true));
				docs.saveAll(found);
			}
			case REJECT -> {
				if (!access.canAdminister(callerId, p)) {
					throw OrgScopeEvaluator.forbidden();
				}
				if (req.reason() == null || req.reason().isBlank()) {
					throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "REASON_REQUIRED", "A rejection reason is required");
				}
				p.setKycStatus(KycStatus.REJECTED);
				review(p, callerId, req.reason().trim());
			}
		}
		p = players.saveAndFlush(p);
		return view(p, users.findById(p.getUserId()).orElseThrow());
	}

	/** Called by roster approval so the approving organization can see (and manage) the player from then on. */
	@Transactional
	public void addPlayerMembership(UUID userId, UUID orgId, UUID assignedBy) {
		if (memberships.findByUserIdAndOrgIdAndRole(userId, orgId, Role.PLAYER).isPresent()) {
			var m = memberships.findByUserIdAndOrgIdAndRole(userId, orgId, Role.PLAYER).get();
			m.setStatus(com.inningshq.creaseos.security.MembershipStatus.ACTIVE);
			memberships.save(m);
			return;
		}
		OrgMembership m = new OrgMembership();
		m.setUserId(userId);
		m.setOrgId(orgId);
		m.setRole(Role.PLAYER);
		m.setAssignedBy(assignedBy);
		memberships.save(m);
	}

	private void requireManage(UUID callerId, Player p) {
		if (!access.canManage(callerId, p)) {
			throw OrgScopeEvaluator.forbidden();
		}
	}

	private static void requireFrom(KycStatus from, Set<KycStatus> allowed) {
		if (!allowed.contains(from)) {
			throw new ApiException(HttpStatus.CONFLICT, "INVALID_TRANSITION", "KYC status " + from + " cannot change this way");
		}
	}

	private static ApiException unmet(String msg) {
		return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "KYC_REQUIREMENTS_NOT_MET", msg);
	}

	/** Documents of the given types whose file really exists in storage. */
	private List<PlayerDocument> presentDocs(Player p, Set<DocType> types) {
		return docs.findByPlayerId(p.getId()).stream()
				.filter(d -> types.contains(d.getDocType()) && storage.exists(d.getObjectKey())).toList();
	}

	private static void review(Player p, UUID reviewer, String reason) {
		p.setKycReviewedBy(reviewer);
		p.setKycReviewedAt(Instant.now());
		p.setKycRejectionReason(reason);
	}

	private PlayerView view(Player p, User u) {
		return new PlayerView(p.getId(), p.getUserId(), p.getPlayerCode(), p.getQrToken(), u.getFullName(), u.getPhone(),
				p.getDateOfBirth(), p.getGender(), p.getBattingStyle(), p.getBowlingStyle(), p.isWicketKeeper(),
				p.getAadhaarLast4(), p.getKycStatus(), p.getKycRejectionReason(), access.orgIds(p));
	}
}
