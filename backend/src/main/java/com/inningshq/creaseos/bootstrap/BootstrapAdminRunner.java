package com.inningshq.creaseos.bootstrap;

import com.inningshq.creaseos.org.OrgDtos.CreateOrgRequest;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.org.OrgService;
import com.inningshq.creaseos.org.OrgType;
import com.inningshq.creaseos.org.Organization;
import com.inningshq.creaseos.security.MembershipStatus;
import com.inningshq.creaseos.security.OrgMembership;
import com.inningshq.creaseos.security.OrgMembershipRepository;
import com.inningshq.creaseos.security.PlatformAdmins;
import com.inningshq.creaseos.security.Role;
import com.inningshq.creaseos.user.User;
import com.inningshq.creaseos.user.UserRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates the first SUPER_ADMIN (and the root organization) from environment variables, once. Nothing is created unless
 * both BOOTSTRAP_ADMIN_PHONE and BOOTSTRAP_ADMIN_PASSWORD are set, and nothing happens once that phone is a SUPER_ADMIN
 * (the password is never reset on a restart). Remove the password variable after the first start.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 1) // after the dev seeders, before the platform admin report
public class BootstrapAdminRunner implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(BootstrapAdminRunner.class);

	private final String phone;
	private final String password;
	private final String name;
	private final String rootCode;
	private final String rootName;
	private final UserRepository users;
	private final OrgRepository orgs;
	private final OrgService orgService;
	private final OrgMembershipRepository memberships;
	private final PasswordEncoder encoder;
	private final TransactionTemplate tx;
	private final PlatformAdmins platformAdmins;

	public BootstrapAdminRunner(@Value("${app.bootstrap.admin-phone:}") String phone,
			@Value("${app.bootstrap.admin-password:}") String password,
			@Value("${app.bootstrap.admin-name:Platform Admin}") String name,
			@Value("${app.bootstrap.root-org-code:mpca}") String rootCode,
			@Value("${app.bootstrap.root-org-name:Madhya Pradesh Cricket Association}") String rootName, UserRepository users,
			OrgRepository orgs, OrgService orgService, OrgMembershipRepository memberships, PasswordEncoder encoder,
			TransactionTemplate tx, PlatformAdmins platformAdmins) {
		this.phone = phone;
		this.password = password;
		this.name = name;
		this.rootCode = rootCode;
		this.rootName = rootName;
		this.users = users;
		this.orgs = orgs;
		this.orgService = orgService;
		this.memberships = memberships;
		this.encoder = encoder;
		this.tx = tx;
		this.platformAdmins = platformAdmins;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (phone.isBlank() || password.isBlank()) {
			return;
		}
		tx.executeWithoutResult(s -> {
			var existing = users.findByPhone(phone);
			if (existing.isPresent() && !memberships.findByUserIdAndRoleAndStatus(existing.get().getId(), Role.SUPER_ADMIN,
					MembershipStatus.ACTIVE).isEmpty()) {
				return; // already set up: never touch the password again
			}
			UUID rootId = orgs.findByCode(rootCode).map(Organization::getId).orElseGet(() -> orgService
					.createUnchecked(new CreateOrgRequest(rootCode, rootName, OrgType.STATE, null, "Indore", null, null)).id());
			User u = users.findByPhone(phone).orElseGet(() -> {
				User n = new User();
				n.setPhone(phone);
				n.setFullName(name);
				return n;
			});
			u.setPasswordHash(encoder.encode(password));
			u = users.saveAndFlush(u);
			OrgMembership m = new OrgMembership();
			m.setUserId(u.getId());
			m.setOrgId(rootId);
			m.setRole(Role.SUPER_ADMIN);
			memberships.saveAndFlush(m);
			platformAdmins.add(u.getId());
			log.info("Bootstrap: created SUPER_ADMIN {} at organization {}", phone, rootCode);
		});
	}
}
