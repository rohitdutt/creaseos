package com.inningshq.creaseos.bootstrap;

import com.inningshq.creaseos.org.OrgDtos.CreateOrgRequest;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.org.OrgService;
import com.inningshq.creaseos.org.OrgType;
import com.inningshq.creaseos.player.Gender;
import com.inningshq.creaseos.player.AgeGroup;
import com.inningshq.creaseos.player.PlayerDtos.CreatePlayerRequest;
import com.inningshq.creaseos.player.PlayerService;
import com.inningshq.creaseos.season.Season;
import com.inningshq.creaseos.season.SeasonRepository;
import com.inningshq.creaseos.security.OrgMembership;
import com.inningshq.creaseos.security.OrgMembershipRepository;
import com.inningshq.creaseos.security.PlatformAdmins;
import com.inningshq.creaseos.security.Role;
import com.inningshq.creaseos.tournament.BallType;
import com.inningshq.creaseos.tournament.CompetitionLevel;
import com.inningshq.creaseos.tournament.KycPolicy;
import com.inningshq.creaseos.tournament.TournamentDtos.CreateTournamentRequest;
import com.inningshq.creaseos.tournament.TournamentFormat;
import com.inningshq.creaseos.tournament.TournamentService;
import com.inningshq.creaseos.user.User;
import com.inningshq.creaseos.user.UserRepository;
import java.time.LocalDate;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Demo pyramid for local development, only with the "dev" profile: MPCA > IDCA > 2 clubs + 2 schools in Indore, the
 * 2026-27 season, two tournaments and one demo login per role. Runs once (skipped when the "idca" organization exists).
 * The demo password is DEMO_PASSWORD; if unset a random one is generated and logged once. Never enable in production.
 */
@Component
@Profile("dev")
@Order(20)
public class DemoDataSeeder implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

	private final String configuredPassword;
	private final OrgRepository orgs;
	private final OrgService orgService;
	private final UserRepository users;
	private final OrgMembershipRepository memberships;
	private final SeasonRepository seasons;
	private final TournamentService tournaments;
	private final PlayerService players;
	private final PasswordEncoder encoder;
	private final TransactionTemplate tx;
	private final PlatformAdmins platformAdmins;

	public DemoDataSeeder(@Value("${DEMO_PASSWORD:}") String configuredPassword, OrgRepository orgs, OrgService orgService,
			UserRepository users, OrgMembershipRepository memberships, SeasonRepository seasons, TournamentService tournaments,
			PlayerService players, PasswordEncoder encoder, TransactionTemplate tx, PlatformAdmins platformAdmins) {
		this.configuredPassword = configuredPassword;
		this.orgs = orgs;
		this.orgService = orgService;
		this.users = users;
		this.memberships = memberships;
		this.seasons = seasons;
		this.tournaments = tournaments;
		this.players = players;
		this.encoder = encoder;
		this.tx = tx;
		this.platformAdmins = platformAdmins;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (orgs.existsByCode("idca")) {
			return;
		}
		String password = configuredPassword.isBlank() ? UUID.randomUUID().toString().replace("-", "").substring(0, 16) : configuredPassword;
		tx.executeWithoutResult(s -> seed(password));
		log.info("Demo data created. Logins (phone / role): +919000000001 MPCA super admin, +919000000002 IDCA admin, "
				+ "+919000000003 club manager, +919000000004 school coordinator, +919000000005 scorer, +919000000006 player. "
				+ "{}", configuredPassword.isBlank() ? "Generated demo password: " + password : "Password is DEMO_PASSWORD.");
	}

	private void seed(String password) {
		UUID mpca = orgs.findByCode("mpca").map(o -> o.getId()).orElseGet(() -> org("mpca", "Madhya Pradesh Cricket Association", OrgType.STATE, null));
		UUID idca = org("idca", "Indore Division Cricket Association", OrgType.DIVISION, mpca);
		UUID club1 = org("indore_cc", "Indore Cricket Club", OrgType.CLUB, idca);
		UUID club2 = org("holkar_cc", "Holkar Cricket Club", OrgType.CLUB, idca);
		UUID school1 = org("dps_indore", "Demo Public School Indore", OrgType.SCHOOL, idca);
		UUID school2 = org("st_paul_indore", "St Paul Demo School Indore", OrgType.SCHOOL, idca);

		platformAdmins.add(user("+919000000001", "Demo MPCA Admin", password, mpca, Role.SUPER_ADMIN));
		UUID idcaAdmin = user("+919000000002", "Demo IDCA Admin", password, idca, Role.ORG_ADMIN);
		UUID clubMgr = user("+919000000003", "Demo Club Manager", password, club1, Role.CLUB_MANAGER);
		UUID coordinator = user("+919000000004", "Demo School Coordinator", password, school1, Role.SCHOOL_COORDINATOR);
		user("+919000000005", "Demo Scorer", password, idca, Role.SCORER);

		UUID idcaSeason = season(idca);
		season(club1);
		season(club2);
		UUID school1Season = season(school1);
		season(school2);
		season(mpca);

		// Inter-School U12, 15 overs, basic school ID is enough
		tournaments.create(new CreateTournamentRequest(school1, school1Season, "Inter-School U12 15-over Cup",
				CompetitionLevel.INTER_SCHOOL, AgeGroup.U12, TournamentFormat.CUSTOM_OVERS, BallType.LEATHER, 15,
				KycPolicy.BASIC_SCHOOL_ID, null, null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 20)), coordinator);
		// IDCA club T20, strict association KYC
		tournaments.create(new CreateTournamentRequest(idca, idcaSeason, "IDCA Club T20 League",
				CompetitionLevel.INTER_CLUB, AgeGroup.SENIOR, TournamentFormat.T20, BallType.LEATHER, null,
				KycPolicy.STRICT_ASSOCIATION_KYC, null, null, LocalDate.of(2026, 12, 5), LocalDate.of(2027, 1, 15)), idcaAdmin);

		var p = players.register(new CreatePlayerRequest(club1, "Demo Player", "+919000000006", null,
				LocalDate.of(2000, 5, 17), Gender.MALE, null, null, false, null), clubMgr);
		User pu = users.findById(p.userId()).orElseThrow();
		pu.setPasswordHash(encoder.encode(password));
		users.save(pu);
	}

	private UUID org(String code, String name, OrgType type, UUID parent) {
		return orgService.createUnchecked(new CreateOrgRequest(code, name, type, parent, "Indore", "Indore", null)).id();
	}

	private UUID user(String phone, String name, String password, UUID orgId, Role role) {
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
		m.setOrgId(orgId);
		m.setRole(role);
		memberships.saveAndFlush(m);
		return u.getId();
	}

	private UUID season(UUID orgId) {
		Season s = new Season();
		s.setOrgId(orgId);
		s.setName("2026-27");
		s.setStartDate(LocalDate.of(2026, 4, 1));
		s.setEndDate(LocalDate.of(2027, 3, 31));
		s.setAgeCutoffDate(LocalDate.of(2026, 9, 1));
		s.setActive(true);
		return seasons.saveAndFlush(s).getId();
	}
}
