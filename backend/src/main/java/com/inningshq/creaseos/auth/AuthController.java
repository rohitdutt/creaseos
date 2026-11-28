package com.inningshq.creaseos.auth;

import com.inningshq.creaseos.auth.AuthDtos.LoginRequest;
import com.inningshq.creaseos.auth.AuthDtos.MeResponse;
import com.inningshq.creaseos.auth.AuthDtos.RefreshRequest;
import com.inningshq.creaseos.auth.AuthDtos.RegisterRequest;
import com.inningshq.creaseos.auth.AuthDtos.UserView;
import com.inningshq.creaseos.common.ApiResponse;
import com.inningshq.creaseos.security.JwtService.TokenPair;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final AuthService service;

	public AuthController(AuthService service) {
		this.service = service;
	}

	@PostMapping("/register")
	public ResponseEntity<ApiResponse<UserView>> register(@Valid @RequestBody RegisterRequest req) {
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(service.register(req)));
	}

	@PostMapping("/login")
	public ApiResponse<TokenPair> login(@Valid @RequestBody LoginRequest req) {
		return ApiResponse.ok(service.login(req));
	}

	@PostMapping("/refresh")
	public ApiResponse<TokenPair> refresh(@Valid @RequestBody RefreshRequest req) {
		return ApiResponse.ok(service.refresh(req.refreshToken()));
	}

	@GetMapping("/me")
	public ApiResponse<MeResponse> me(@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(service.me(UUID.fromString(jwt.getSubject())));
	}
}
