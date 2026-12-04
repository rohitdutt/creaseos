package com.inningshq.creaseos.bootstrap;

import com.inningshq.creaseos.org.OrgDtos.CreateOrgRequest;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.org.OrgService;
import com.inningshq.creaseos.org.OrgType;
import com.inningshq.creaseos.org.Organization;
import com.inningshq.creaseos.player.AgeGroup;
import com.inningshq.creaseos.player.BattingStyle;
import com.inningshq.creaseos.player.Gender;
import com.inningshq.creaseos.player.KycStatus;
import com.inningshq.creaseos.player.Player;
import com.inningshq.creaseos.player.PlayerDtos.CreatePlayerRequest;
import com.inningshq.creaseos.player.PlayerRepository;
import com.inningshq.creaseos.player.PlayerService;
import com.inningshq.creaseos.roster.AffiliationTier;
import com.inningshq.creaseos.roster.RosterService;
import com.inningshq.creaseos.roster.RosterService.SubmitRosterRequest;
import com.inningshq.creaseos.season.Season;
import com.inningshq.creaseos.season.SeasonRepository;
import com.inningshq.creaseos.tournament.BallType;
import com.inningshq.creaseos.tournament.CompetitionLevel;
import com.inningshq.creaseos.tournament.KycPolicy;
import com.inningshq.creaseos.tournament.TournamentDtos.AddSquadPlayerRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.CreateTeamRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.CreateTournamentRequest;
import com.inningshq.creaseos.tournament.TournamentFormat;
import com.inningshq.creaseos.tournament.TournamentRepositories.TournamentRepository;
import com.inningshq.creaseos.tournament.TournamentService;
import com.inningshq.creaseos.tournament.TournamentStatus;
import com.inningshq.creaseos.user.User;
import com.inningshq.creaseos.user.UserRepository;
import com.inningshq.creaseos.venue.PitchType;
import com.inningshq.creaseos.venue.Venue;
import com.inningshq.creaseos.venue.VenueController.VenueRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sample data for trying out tournaments, only with the "dev" profile, on top of {@link DemoDataSeeder}: 8 clubs and
 * 8 schools under IDCA with 14 verified, rostered players each, two grounds, and one T20 tournament open for
 * registration with the 8 club squads filled. Runs once, in one transaction (skipped when that tournament exists).
 * Players have no password: sign in with the demo admin logins. KYC is marked verified without documents, which is
 * only acceptable because this is made-up data.
 */
@Component
@Profile("dev")
@Order(30)
public class SampleTournamentSeeder implements ApplicationRunner {

	public static final String TOURNAMENT_NAME = "IDCA Winter T20 Cup (sample)";

	private static final List<Side> CLUBS = List.of(
			new Side("indore_cc", "Indore Cricket Club"), new Side("holkar_cc", "Holkar Cricket Club"),
			new Side("mhow_cc", "Mhow Cricket Club"), new Side("vijay_nagar_cc", "Vijay Nagar Cricket Club"),
			new Side("rajwada_cc", "Rajwada Cricket Club"), new Side("palasia_cc", "Palasia Cricket Club"),
			new Side("khajrana_cc", "Khajrana Cricket Club"), new Side("annapurna_cc", "Annapurna Cricket Club"));

	private static final List<Side> SCHOOLS = List.of(
			new Side("dps_indore", "Demo Public School Indore"), new Side("st_paul_indore", "St Paul Demo School Indore"),
			new Side("sunrise_school", "Sunrise Demo School"), new Side("green_valley", "Green Valley Demo School"),
			new Side("narmada_school", "Narmada Demo School"), new Side("malwa_academy", "Malwa Demo High School"),
			new Side("lotus_school", "Lotus Demo School"), new Side("vidya_school", "Vidya Demo School"));

	public static final List<String> SCHOOL_CODES = SCHOOLS.stream().map(Side::code).toList();

	private static final int SQUAD = 14;
	private static final String SEASON = "2026-27";
	private static final String[] FIRST = {"Aarav", "Vivaan", "Aditya", "Arjun", "Ishaan", "Kabir", "Rohan", "Dev",
			"Yash", "Karan", "Nikhil", "Pranav", "Siddharth", "Tanmay", "Harsh", "Manav"};
	private static final String[] LAST = {"Sharma", "Verma", "Patel", "Joshi", "Yadav", "Chouhan", "Dubey", "Tiwari",
			"Solanki", "Mishra", "Rathore", "Pandey", "Malviya", "Jain"};

	private static final Logger log = LoggerFactory.getLogger(SampleTournamentSeeder.class);

	private record Side(String code, String name) {
	}

	private final OrgRepository orgs;
	private final OrgService orgService;
	private final UserRepository users;
	private final SeasonRepository seasons;
	private final PlayerService playerService;
	private final PlayerRepository players;
	private final RosterService rosters;
	private final TournamentService tournaments;
	private final TournamentRepository tournamentRepo;
	private final VenueRepository venues;
	private final TransactionTemplate tx;

	public SampleTournamentSeeder(OrgRepository orgs, OrgService orgService, UserRepository users, SeasonRepository seasons,
			PlayerService playerService, PlayerRepository players, RosterService rosters, TournamentService tournaments,
			TournamentRepository tournamentRepo, VenueRepository venues, TransactionTemplate tx) {
		this.orgs = orgs;
		this.orgService = orgService;
		this.users = users;
		this.seasons = seasons;
		this.playerService = playerService;
		this.players = players;
		this.rosters = rosters;
		this.tournaments = tournaments;
		this.tournamentRepo = tournamentRepo;
		this.venues = venues;
		this.tx = tx;
	}

	@Override
	public void run(ApplicationArguments args) {
		var idca = orgs.findByCode("idca");
		var admin = users.findByPhone("+919000000001");
		if (idca.isEmpty() || admin.isEmpty()) {
			log.warn("Sample tournament data skipped: the demo organization 'idca' or the demo MPCA admin is missing");
			return;
		}
		tx.executeWithoutResult(s -> {
			UUID host = idca.get().getId();
			UUID caller = admin.get().getId();
			boolean done = tournamentRepo.findAll().stream()
					.anyMatch(t -> t.getHostOrgId().equals(host) && TOURNAMENT_NAME.equals(t.getName()));
			if (!done) {
				seed(host, caller);
				log.info("Sample data created: {} clubs and {} schools with {} players each, grounds, and '{}'",
						CLUBS.size(), SCHOOLS.size(), SQUAD, TOURNAMENT_NAME);
			}
		});
	}

	private void seed(UUID idca, UUID caller) {
		UUID season = season(idca);
		venue(idca, "Holkar Stadium Practice Ground (sample)", "Race Course Road", PitchType.TURF);
		venue(idca, "Nehru Stadium Ground (sample)", "Nehru Stadium Road", PitchType.MATTING);

		List<UUID> clubIds = new ArrayList<>();
		List<List<UUID>> clubSquads = new ArrayList<>();
		for (int i = 0; i < CLUBS.size(); i++) {
			UUID org = org(CLUBS.get(i), OrgType.CLUB, idca);
			clubIds.add(org);
			clubSquads.add(squad(false, i, org, season, caller));
		}
		for (int i = 0; i < SCHOOLS.size(); i++) {
			squad(true, i, org(SCHOOLS.get(i), OrgType.SCHOOL, idca), season, caller);
		}

		var t = tournaments.create(new CreateTournamentRequest(idca, season, TOURNAMENT_NAME, CompetitionLevel.INTER_CLUB,
				AgeGroup.SENIOR, TournamentFormat.T20, BallType.LEATHER, null, KycPolicy.STRICT_ASSOCIATION_KYC, null, null,
				LocalDate.of(2026, 12, 12), LocalDate.of(2027, 1, 10)), caller);
		tournaments.changeStatus(t.id(), TournamentStatus.REGISTRATION_OPEN, caller);
		for (int i = 0; i < CLUBS.size(); i++) {
			var team = tournaments.addTeam(t.id(),
					new CreateTeamRequest(clubIds.get(i), CLUBS.get(i).name(), i < 4 ? "A" : "B"), caller);
			List<UUID> squad = clubSquads.get(i);
			for (int n = 0; n < squad.size(); n++) {
				tournaments.addSquadPlayer(t.id(), team.id(), new AddSquadPlayerRequest(squad.get(n), null, n == 0, n == 1), caller);
			}
		}
	}

	private UUID org(Side side, OrgType type, UUID parent) {
		return orgs.findByCode(side.code()).map(Organization::getId).orElseGet(() -> orgService
				.createUnchecked(new CreateOrgRequest(side.code(), side.name(), type, parent, "Indore", "Indore", null)).id());
	}

	private UUID season(UUID orgId) {
		return seasons.findAll().stream().filter(s -> s.getOrgId().equals(orgId) && SEASON.equals(s.getName()))
				.map(Season::getId).findFirst().orElseGet(() -> {
					Season s = new Season();
					s.setOrgId(orgId);
					s.setName(SEASON);
					s.setStartDate(LocalDate.of(2026, 4, 1));
					s.setEndDate(LocalDate.of(2027, 3, 31));
					s.setAgeCutoffDate(LocalDate.of(2026, 9, 1));
					s.setActive(true);
					return seasons.saveAndFlush(s).getId();
				});
	}

	private void venue(UUID owner, String name, String address, PitchType pitch) {
		if (venues.findByOwnerOrgIdAndActiveTrueOrderByNameAsc(owner).stream().anyMatch(v -> v.getName().equals(name))) {
			return;
		}
		Venue v = new Venue();
		v.setOwnerOrgId(owner);
		v.setName(name);
		v.setAddress(address);
		v.setCity("Indore");
		v.setPitchType(pitch);
		venues.save(v);
	}

	/** Registers, verifies and rosters one side: seniors for a club, under-12s for a school. */
	private List<UUID> squad(boolean school, int side, UUID orgId, UUID season, UUID caller) {
		List<UUID> ids = new ArrayList<>();
		for (int n = 0; n < SQUAD; n++) {
			String phone = phone(school, side, n);
			if (users.findByPhone(phone).isPresent()) {
				throw new IllegalStateException("Sample player phone " + phone + " is already in use");
			}
			String name = FIRST[(side * 3 + n) % FIRST.length] + " " + LAST[(side * 5 + n + (school ? 7 : 0)) % LAST.length];
			// School players are 10 or 11 on the 1 Sep 2026 cutoff; club players are adults.
			LocalDate born = school ? LocalDate.of(2015, 1, 10).plusDays(n * 23L + side)
					: LocalDate.of(1994, 2, 1).plusMonths(n * 7L + side);
			var view = playerService.register(new CreatePlayerRequest(orgId, name, phone, null, born, Gender.MALE,
					n % 4 == 3 ? BattingStyle.LEFT_HAND : BattingStyle.RIGHT_HAND, null, n == 1, null), caller);
			Player p = players.findById(view.id()).orElseThrow();
			p.setKycStatus(school ? KycStatus.BASIC_VERIFIED : KycStatus.VERIFIED);
			p.setKycReviewedBy(caller);
			p.setKycReviewedAt(Instant.now());
			players.saveAndFlush(p);
			var roster = rosters.submit(new SubmitRosterRequest(p.getId(), orgId,
					school ? AffiliationTier.SCHOOL : AffiliationTier.CLUB, season, school ? AgeGroup.U12 : AgeGroup.SENIOR), caller);
			rosters.approve(roster.id(), caller);
			ids.add(p.getId());
		}
		return ids;
	}

	/** Made-up numbers in a block of their own: +91 90001 sss nn (clubs) and +91 90002 sss nn (schools). */
	private static String phone(boolean school, int side, int n) {
		return String.format("+919000%d%03d%02d", school ? 2 : 1, side, n);
	}
}
