package com.inningshq.creaseos.tournament;

import com.inningshq.creaseos.common.ApiResponse;
import com.inningshq.creaseos.tournament.TournamentDtos.AddSquadPlayerRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.CreateMatchRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.CreateTeamRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.CreateTournamentRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.FixtureView;
import com.inningshq.creaseos.tournament.TournamentDtos.MatchView;
import com.inningshq.creaseos.tournament.TournamentDtos.SquadPlayerView;
import com.inningshq.creaseos.tournament.TournamentDtos.StatusRequest;
import com.inningshq.creaseos.tournament.TournamentDtos.TeamSummary;
import com.inningshq.creaseos.tournament.TournamentDtos.TeamView;
import com.inningshq.creaseos.tournament.TournamentDtos.TournamentView;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class TournamentController {

	private final TournamentService service;

	public TournamentController(TournamentService service) {
		this.service = service;
	}

	@PostMapping("/tournaments")
	public ResponseEntity<ApiResponse<TournamentView>> create(@Valid @RequestBody CreateTournamentRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(service.create(req, caller(jwt))));
	}

	@GetMapping("/tournaments")
	public ApiResponse<List<TournamentView>> hosted(@RequestParam UUID orgId, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.hosted(orgId, caller(jwt)));
	}

	@GetMapping("/tournaments/{id}")
	public ApiResponse<TournamentView> view(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.view(id, caller(jwt)));
	}

	@GetMapping("/tournaments/{id}/teams")
	public ApiResponse<List<TeamSummary>> teams(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.teamsOf(id, caller(jwt)));
	}

	@GetMapping("/tournaments/{id}/fixtures")
	public ApiResponse<List<FixtureView>> fixtures(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.fixtures(id, caller(jwt)));
	}

	@PatchMapping("/tournaments/{id}/status")
	public ApiResponse<TournamentView> status(@PathVariable UUID id, @Valid @RequestBody StatusRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.changeStatus(id, req.status(), caller(jwt)));
	}

	@PostMapping("/tournaments/{id}/teams")
	public ResponseEntity<ApiResponse<TeamView>> addTeam(@PathVariable UUID id, @Valid @RequestBody CreateTeamRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(service.addTeam(id, req, caller(jwt))));
	}

	@PostMapping("/tournaments/{id}/teams/{teamId}/squad")
	public ResponseEntity<ApiResponse<SquadPlayerView>> addSquadPlayer(@PathVariable UUID id, @PathVariable UUID teamId,
			@Valid @RequestBody AddSquadPlayerRequest req, @AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ApiResponse.ok(service.addSquadPlayer(id, teamId, req, caller(jwt))));
	}

	@GetMapping("/tournaments/{id}/teams/{teamId}/squad")
	public ApiResponse<List<SquadPlayerView>> squad(@PathVariable UUID id, @PathVariable UUID teamId,
			@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.squad(id, teamId, caller(jwt)));
	}

	@DeleteMapping("/tournaments/{id}/teams/{teamId}/squad/{playerId}")
	public ResponseEntity<Void> removeSquadPlayer(@PathVariable UUID id, @PathVariable UUID teamId,
			@PathVariable UUID playerId, @AuthenticationPrincipal Jwt jwt) {
		service.removeSquadPlayer(id, teamId, playerId, caller(jwt));
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/tournaments/{id}/matches")
	public ResponseEntity<ApiResponse<MatchView>> addMatch(@PathVariable UUID id,
			@Valid @RequestBody CreateMatchRequest req, @AuthenticationPrincipal Jwt jwt) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(service.addMatch(id, req, caller(jwt))));
	}

	// ---- public, no login ----

	@GetMapping("/public/tournaments")
	public ApiResponse<List<TournamentView>> publicList(@RequestParam(required = false) CompetitionLevel competitionLevel,
			@RequestParam(required = false) UUID orgId) {
		return ApiResponse.ok(service.publicList(competitionLevel, orgId));
	}

	@GetMapping("/public/tournaments/{id}/fixtures")
	public ApiResponse<List<FixtureView>> publicFixtures(@PathVariable UUID id) {
		return ApiResponse.ok(service.publicFixtures(id));
	}

	private static UUID caller(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
