package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;

import com.inningshq.creaseos.bootstrap.SampleTournamentSeeder;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.player.AgeGroup;
import com.inningshq.creaseos.roster.AffiliationTier;
import com.inningshq.creaseos.roster.RosterService;
import com.inningshq.creaseos.tournament.BallType;
import com.inningshq.creaseos.tournament.CompetitionLevel;
import com.inningshq.creaseos.tournament.KycPolicy;
import com.inningshq.creaseos.tournament.Tournament;
import com.inningshq.creaseos.tournament.TournamentDtos.AddSquadPlayerRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.CreateTeamRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.CreateTournamentRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.TournamentView;
import com.inningshq.creaseos.tournament.TournamentFormat;
import com.inningshq.creaseos.tournament.TournamentRepositories.SquadRepository;
import com.inningshq.creaseos.tournament.TournamentRepositories.TeamRepository;
import com.inningshq.creaseos.tournament.TournamentRepositories.TournamentRepository;
import com.inningshq.creaseos.tournament.TournamentService;
import com.inningshq.creaseos.tournament.TournamentStatus;
import com.inningshq.creaseos.user.UserRepository;
import com.inningshq.creaseos.venue.VenueController.VenueRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

/** The dev-profile sample data: enough to start a tournament, and safe to run again. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "dev"})
class SampleTournamentSeedTests {

	@Autowired
	SampleTournamentSeeder seeder;
	@Autowired
	TournamentService tournaments;
	@Autowired
	OrgRepository orgs;
	@Autowired
	UserRepository users;
	@Autowired
	VenueRepository venues;
	@Autowired
	RosterService rosters;
	@Autowired
	TournamentRepository allTournaments;
	@Autowired
	TeamRepository teams;
	@Autowired
	SquadRepository squads;

	@Test
	void sampleTournamentHasEightFullSquadsAndRunningTheSeedAgainChangesNothing() {
		UUID admin = users.findByPhone("+919000000002").orElseThrow().getId();
		UUID idca = orgs.findByCode("idca").orElseThrow().getId();
		long userCount = users.count();
		long venueCount = venues.count();

		seeder.run(new DefaultApplicationArguments());

		assertThat(users.count()).isEqualTo(userCount);
		assertThat(venues.count()).isEqualTo(venueCount);
		assertThat(venues.findByOwnerOrgIdAndActiveTrueOrderByNameAsc(idca)).hasSizeGreaterThanOrEqualTo(2);
		List<Tournament> samples = samples(idca);
		assertThat(samples).hasSize(1);
		assertThat(samples.get(0).getStatus()).isEqualTo(TournamentStatus.REGISTRATION_OPEN);
		assertThat(teams.findByTournamentId(samples.get(0).getId())).hasSize(8)
				.allSatisfy(t -> assertThat(squads.countByIdTeamId(t.getId())).isEqualTo(14));
	}

	@Test
	void aNewSchoolTournamentCanBeStartedFromTheSeededSchoolsAndPlayers() {
		UUID admin = users.findByPhone("+919000000002").orElseThrow().getId();
		UUID idca = orgs.findByCode("idca").orElseThrow().getId();
		Tournament sample = samples(idca).get(0);

		TournamentView t = tournaments.create(new CreateTournamentRequest(idca, sample.getSeasonId(),
				"Seed check " + UUID.randomUUID(), CompetitionLevel.INTER_SCHOOL, AgeGroup.U12,
				TournamentFormat.CUSTOM_OVERS, BallType.LEATHER, 15, KycPolicy.BASIC_SCHOOL_ID, null, null,
				LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 30)), admin);
		for (String code : SampleTournamentSeeder.SCHOOL_CODES) {
			var org = orgs.findByCode(code).orElseThrow();
			var team = tournaments.addTeam(t.id(), new CreateTeamRequest(org.getId(), org.getName(), null), admin);
			for (var entry : rosters.list(org.getId(), null, AffiliationTier.SCHOOL, AgeGroup.U12, admin)) {
				tournaments.addSquadPlayer(t.id(), team.id(), new AddSquadPlayerRequest(entry.playerId(), null, false, false), admin);
			}
		}
		var started = tournaments.changeStatus(t.id(), TournamentStatus.ONGOING, admin);

		assertThat(started.status()).isEqualTo(TournamentStatus.ONGOING);
		assertThat(teams.findByTournamentId(t.id())).hasSize(8)
				.allSatisfy(x -> assertThat(squads.countByIdTeamId(x.getId())).isEqualTo(14));
	}

	private List<Tournament> samples(UUID host) {
		return allTournaments.findAll().stream().filter(
				t -> t.getHostOrgId().equals(host) && SampleTournamentSeeder.TOURNAMENT_NAME.equals(t.getName())).toList();
	}
}
