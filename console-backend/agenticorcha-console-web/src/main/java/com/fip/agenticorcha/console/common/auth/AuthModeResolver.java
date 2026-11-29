package com.fip.agenticorcha.console.common.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Resolves the configured {@link AuthMode} from {@code agenticorcha.auth.mode}.
 *
 * <p><b>No default.</b> A missing or blank property is a startup failure, not a
 * fallback: the historical default was {@code MOCK}, and MOCK synthesizes the
 * principal — roles {@code admin} + {@code platform_admin} — straight from a
 * request header. A missing property therefore meant "anyone who can reach the
 * port can claim to be an admin", which is fail-open.
 *
 * <p>Case-insensitive parsing so config values like {@code "mock"} work without
 * surprise.
 */
@Component
public class AuthModeResolver {

    private final AuthMode mode;

    public AuthModeResolver(@Value("${agenticorcha.auth.mode:}") String mode) {
        this.mode = parse(mode);
    }

    public AuthMode currentMode() {
        return mode;
    }

    public boolean isJwt() {
        return mode == AuthMode.JWT;
    }

    public boolean isMock() {
        return mode == AuthMode.MOCK;
    }

    private static AuthMode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalStateException(
                    "agenticorcha.auth.mode must be set explicitly to JWT or MOCK — it has no default. "
                            + "Falling back to MOCK when the property is missing is fail-open: "
                            + "MOCK mode lets the caller forge identity from request headers "
                            + "(X-Mock-User yields admin + platform_admin). "
                            + "Set agenticorcha.auth.mode=JWT for real deployments.");
        }
        try {
            return AuthMode.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(
                    "Unknown agenticorcha.auth.mode value '" + raw + "'. Expected one of MOCK, JWT.", ex);
        }
    }
}
