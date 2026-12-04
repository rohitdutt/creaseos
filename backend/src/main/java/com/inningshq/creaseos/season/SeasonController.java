package com.inningshq.creaseos.season;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.common.ApiResponse;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.security.OrgScopeEvaluator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orgs/{orgId}/seasons")
public class SeasonController {

	public record CreateSeasonRequest(
			@NotBlank @Pattern(regexp = "^[0-9]{4}-[0-9]{2}$", message = "format 2026-27") String name,
			@NotNull LocalDate startDate, @NotNull LocalDate endDate, @NotNull LocalDate ageCutoffDate,
			Boolean active) {
	}

	public record SeasonView(UUID id, UUID orgId, String name, LocalDate startDate, LocalDate endDate,
			LocalDate ageCutoffDate, Boolean active) {
		static SeasonView of(Season s) {
			return new SeasonView(s.getId(), s.getOrgId(), s.getName(), s.getStartDate(), s.getEndDate(),
					s.getAgeCutoffDate(), s.isActive());
		}
	}

	private final SeasonRepository seasons;
	private final OrgRepository orgs;
	private final OrgScopeEvaluator scope;

	public SeasonController(SeasonRepository seasons, OrgRepository orgs, OrgScopeEvaluator scope) {
		this.seasons = seasons;
		this.orgs = orgs;
		this.scope = scope;
	}

	@PostMapping
	public ResponseEntity<ApiResponse<SeasonView>> create(@PathVariable UUID orgId,
			@Valid @RequestBody CreateSeasonRequest req, @AuthenticationPrincipal Jwt jwt) {
		UUID caller = UUID.fromString(jwt.getSubject());
		if (!orgs.existsById(orgId)) {
			throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Organization not found");
		}
		scope.requireAdminister(caller, orgId);
		if (!req.endDate().isAfter(req.startDate())) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_SEASON", "endDate must be after startDate");
		}
		if (seasons.existsByOrgIdAndName(orgId, req.name())) {
			throw new ApiException(HttpStatus.CONFLICT, "SEASON_EXISTS", "Season already exists for this organization");
		}
		Season s = new Season();
		s.setOrgId(orgId);
		s.setName(req.name());
		s.setStartDate(req.startDate());
		s.setEndDate(req.endDate());
		s.setAgeCutoffDate(req.ageCutoffDate());
		s.setActive(Boolean.TRUE.equals(req.active()));
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(SeasonView.of(seasons.save(s))));
	}

	@GetMapping
	public ApiResponse<List<SeasonView>> list(@PathVariable UUID orgId,
			@RequestParam(defaultValue = "false") boolean includeParents, @AuthenticationPrincipal Jwt jwt) {
		if (!scope.canView(UUID.fromString(jwt.getSubject()), orgId)) {
			throw OrgScopeEvaluator.forbidden();
		}
		List<Season> found = includeParents ? seasons.findUsableBy(orgId) : seasons.findByOrgIdOrderByStartDateDesc(orgId);
		return ApiResponse.ok(found.stream().map(SeasonView::of).toList());
	}
}
