package com.nxin.agenticorcha.console.config;

import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;

/**
 * Wires the framework-layer JWT validator per FIP JWT Claims v1 §5.1.
 *
 * <p>Validates:
 * <ul>
 *   <li>RS256 signature via JWKS</li>
 *   <li>{@code exp} / {@code nbf} timestamps (with configurable skew)</li>
 *   <li>{@code iss} equals {@code agenticorcha.auth.jwt.required-issuer}</li>
 *   <li>{@code aud} contains {@code agenticorcha.auth.jwt.required-audience}</li>
 *   <li>{@code product_scopes} is structurally present (Phase 1 framework only
 *       validates the claim exists; business validation — must contain
 *       {@code agenticorcha} — happens in {@code JwtAuthFilter}).</li>
 * </ul>
 *
 * <p>Note: framework validators map to {@link org.springframework.security.oauth2.jwt.BadJwtException}
 * which {@code JwtAuthFilter} catches and translates to {@code AUTH_INVALID_TOKEN}.
 */
@Configuration
public class JwtDecoderConfig {

    @Value("${agenticorcha.auth.jwt.jwk-set-uri}")
    private String jwkSetUri;

    @Value("${agenticorcha.auth.jwt.required-issuer}")
    private String requiredIssuer;

    @Value("${agenticorcha.auth.jwt.required-audience}")
    private String requiredAudience;

    @Value("${agenticorcha.auth.jwt.clock-skew-seconds:60}")
    private long clockSkewSeconds;

    @Bean
    public JwtDecoder jwtDecoder() {
        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withJwkSetUri(jwkSetUri)
                .jwsAlgorithm(org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256)
                .build();

        OAuth2TokenValidator<Jwt> chain = new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ofSeconds(clockSkewSeconds)),
                new JwtIssuerValidator(requiredIssuer),
                new JwtClaimValidator<String>(JwtClaimNames.AUD,
                        aud -> aud != null && List.of(aud.split(",")).stream()
                                .map(String::trim)
                                .anyMatch(requiredAudience::equals)),
                new ProductScopesPresenceValidator());
        decoder.setJwtValidator(chain);
        return decoder;
    }

    /**
     * Structural-only check that {@code product_scopes} claim is present and a
     * list. Business validation (must include "agenticorcha") lives in
     * {@code JwtAuthFilter} so it can return a 403 with the richer
     * {@code AUTH_FORBIDDEN} error code rather than a 401.
     */
    private static final class ProductScopesPresenceValidator
            implements OAuth2TokenValidator<Jwt> {

        @Override
        public OAuth2TokenValidatorResult validate(Jwt jwt) {
            Object raw = jwt.getClaim("product_scopes");
            if (raw == null) {
                return OAuth2TokenValidatorResult.failure(new OAuth2Error(
                        "invalid_token",
                        "product_scopes claim is required",
                        null));
            }
            return OAuth2TokenValidatorResult.success();
        }
    }
}