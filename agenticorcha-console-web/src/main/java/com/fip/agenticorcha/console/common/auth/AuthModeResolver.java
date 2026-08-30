package com.nxin.agenticorcha.console.common.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Resolves the configured {@link AuthMode} from {@code agenticorcha.auth.mode}.
 * Defaults to {@link AuthMode#JWT} if the property is missing (matches prod
 * expectations). Case-insensitive parsing so config values like {@code "mock"}
 * work without surprise.
 */
@Component
public class AuthModeResolver {

    private final AuthMode mode;

    public AuthModeResolver(@Value("${agenticorcha.auth.mode:JWT}") String mode) {
        this.mode = parse(mode);
    }

    public AuthMode currentMode() {
        return mode;
    }

    private static AuthMode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return AuthMode.JWT;
        }
        try {
            return AuthMode.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(
                    "Unknown agenticorcha.auth.mode value '" + raw + "'. Expected one of JWT, MOCK, CAS.", ex);
        }
    }
}