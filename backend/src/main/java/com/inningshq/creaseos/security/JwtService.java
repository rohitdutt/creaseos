package com.inningshq.creaseos.security;

import com.inningshq.creaseos.common.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

	public static final String TYPE_ACCESS = "access";
	public static final String TYPE_REFRESH = "refresh";

	public record TokenPair(String accessToken, String refreshToken, String tokenType, long expiresInSeconds) {
	}

	private final JwtEncoder encoder;
	private final JwtDecoder refreshDecoder;
	private final JwtProperties props;

	public JwtService(JwtEncoder encoder, SecretKey jwtKey, JwtProperties props) {
		this.encoder = encoder;
		this.props = props;
		NimbusJwtDecoder d = NimbusJwtDecoder.withSecretKey(jwtKey).macAlgorithm(MacAlgorithm.HS256).build();
		d.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefault(),
				typeValidator(TYPE_REFRESH)));
		this.refreshDecoder = d;
	}

	public TokenPair issue(UUID userId) {
		return new TokenPair(sign(userId, TYPE_ACCESS, props.accessTtl()), sign(userId, TYPE_REFRESH, props.refreshTtl()),
				"Bearer", props.accessTtl().toSeconds());
	}

	/** Returns the user id of a valid refresh token, or throws 401. */
	public UUID parseRefresh(String token) {
		try {
			Jwt jwt = refreshDecoder.decode(token);
			return UUID.fromString(jwt.getSubject());
		} catch (JwtException | IllegalArgumentException e) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN", "Invalid or expired refresh token");
		}
	}

	private String sign(UUID userId, String type, Duration ttl) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder().subject(userId.toString()).issuedAt(now)
				.expiresAt(now.plus(ttl)).id(UUID.randomUUID().toString()).claim("type", type).build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
				.getTokenValue();
	}

	static OAuth2TokenValidator<Jwt> typeValidator(String expected) {
		return jwt -> expected.equals(jwt.getClaimAsString("type")) ? OAuth2TokenValidatorResult.success()
				: OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Wrong token type", null));
	}
}
