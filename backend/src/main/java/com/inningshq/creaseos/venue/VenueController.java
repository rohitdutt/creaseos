package com.inningshq.creaseos.venue;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.common.ApiResponse;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.security.OrgScopeEvaluator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class VenueController {

	public interface VenueRepository extends JpaRepository<Venue, UUID> {
		List<Venue> findByOwnerOrgIdAndActiveTrueOrderByNameAsc(UUID ownerOrgId);
	}

	public record CreateVenueRequest(@NotNull UUID ownerOrgId, @NotBlank @Size(max = 200) String name,
			@NotBlank @Size(max = 1000) String address, @NotBlank @Size(max = 100) String city,
			@DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
			@DecimalMin("-180") @DecimalMax("180") BigDecimal longitude, PitchType pitchType) {
	}

	public record VenueView(UUID id, UUID ownerOrgId, String name, String address, String city, PitchType pitchType) {
		static VenueView of(Venue v) {
			return new VenueView(v.getId(), v.getOwnerOrgId(), v.getName(), v.getAddress(), v.getCity(), v.getPitchType());
		}
	}

	private final VenueRepository venues;
	private final OrgRepository orgs;
	private final OrgScopeEvaluator scope;

	public VenueController(VenueRepository venues, OrgRepository orgs, OrgScopeEvaluator scope) {
		this.venues = venues;
		this.orgs = orgs;
		this.scope = scope;
	}

	@PostMapping("/venues")
	public ResponseEntity<ApiResponse<VenueView>> create(@Valid @RequestBody CreateVenueRequest req,
			@AuthenticationPrincipal Jwt jwt) {
		UUID caller = UUID.fromString(jwt.getSubject());
		if (!orgs.existsById(req.ownerOrgId())) {
			throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Organization not found");
		}
		scope.requireManageInstitution(caller, req.ownerOrgId());
		Venue v = new Venue();
		v.setOwnerOrgId(req.ownerOrgId());
		v.setName(req.name());
		v.setAddress(req.address());
		v.setCity(req.city());
		v.setLatitude(req.latitude());
		v.setLongitude(req.longitude());
		v.setPitchType(req.pitchType());
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(VenueView.of(venues.save(v))));
	}

	@GetMapping("/orgs/{orgId}/venues")
	public ApiResponse<List<VenueView>> list(@PathVariable UUID orgId, @AuthenticationPrincipal Jwt jwt) {
		if (!scope.canView(UUID.fromString(jwt.getSubject()), orgId)) {
			throw OrgScopeEvaluator.forbidden();
		}
		return ApiResponse.ok(venues.findByOwnerOrgIdAndActiveTrueOrderByNameAsc(orgId).stream().map(VenueView::of).toList());
	}
}
