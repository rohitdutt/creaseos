package com.inningshq.creaseos.auth;

import com.inningshq.creaseos.auth.AuthDtos.LoginRequest;
import com.inningshq.creaseos.auth.AuthDtos.MeResponse;
import com.inningshq.creaseos.auth.AuthDtos.MembershipSummary;
import com.inningshq.creaseos.auth.AuthDtos.RegisterRequest;
import com.inningshq.creaseos.auth.AuthDtos.UserView;
import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.security.JwtService;
import com.inningshq.creaseos.security.JwtService.TokenPair;
import com.inningshq.creaseos.security.MembershipStatus;
import com.inningshq.creaseos.security.OrgMembershipRepository;
import com.inningshq.creaseos.user.User;
import com.inningshq.creaseos.user.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

	private final UserRepository users;
	private final OrgMembershipRepository memberships;
	private final OrgRepository orgs;
	private final PasswordEncoder encoder;
	private final JwtService jwt;
	/** Compared against when the account does not exist, so response time does not reveal which accounts exist. */
	private final String dummyHash;

	public AuthService(UserRepository users, OrgMembershipRepository memberships, OrgRepository orgs,
			PasswordEncoder encoder, JwtService jwt) {
		this.users = users;
		this.memberships = memberships;
		this.orgs = orgs;
		this.encoder = encoder;
		this.jwt = jwt;
		this.dummyHash = encoder.encode(UUID.randomUUID().toString());
	}

	@Transactional
	public UserView register(RegisterRequest req) {
		String email = blankToNull(req.email());
		if (users.existsByPhone(req.phone()) || (email != null && users.existsByEmail(email.toLowerCase()))) {
			throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_EXISTS", "An account with this phone or email already exists");
		}
		User u = new User();
		u.setPhone(req.phone());
		u.setEmail(email == null ? null : email.toLowerCase());
		u.setFullName(req.fullName().trim());
		u.setPasswordHash(encoder.encode(req.password()));
		try {
			u = users.saveAndFlush(u);
		} catch (DataIntegrityViolationException e) {
			throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_EXISTS", "An account with this phone or email already exists");
		}
		return view(u);
	}

	@Transactional
	public TokenPair login(LoginRequest req) {
		String id = req.identifier().trim();
		Optional<User> found = id.contains("@") ? users.findByEmail(id.toLowerCase()) : users.findByPhone(id);
		User u = found.orElse(null);
		String hash = u != null && u.getPasswordHash() != null ? u.getPasswordHash() : dummyHash;
		boolean ok = encoder.matches(req.password(), hash) && u != null && u.isActive();
		if (!ok) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", "Invalid credentials");
		}
		u.setLastLoginAt(Instant.now());
		users.save(u);
		return jwt.issue(u.getId());
	}

	@Transactional(readOnly = true)
	public TokenPair refresh(String refreshToken) {
		UUID userId = jwt.parseRefresh(refreshToken);
		User u = users.findById(userId).filter(User::isActive)
				.orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN", "Invalid or expired refresh token"));
		return jwt.issue(u.getId());
	}

	@Transactional(readOnly = true)
	public MeResponse me(UUID userId) {
		User u = users.findById(userId)
				.orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN", "Unknown user"));
		List<MembershipSummary> ms = memberships.findByUserIdAndStatus(userId, MembershipStatus.ACTIVE).stream()
				.map(m -> new MembershipSummary(m.getOrgId(),
						orgs.findById(m.getOrgId()).map(o -> o.getCode()).orElse(null), m.getRole()))
				.toList();
		return new MeResponse(view(u), ms);
	}

	private static UserView view(User u) {
		return new UserView(u.getId(), u.getPhone(), u.getEmail(), u.getFullName());
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}
}
