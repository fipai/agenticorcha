package com.fip.agenticorcha.console.integration.fip;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Holds the shared X-Internal-Token that this Console uses to call fip's
 * unified gateway write endpoints and admin proxy.
 *
 * <p>Production is expected to inject {@code AGENTICORCHA_FIP_API_TOKEN}
 * via env; {@code application-prod.yml} uses {@code ${VAR:?msg}} which
 * fails fast at startup if missing, and {@link com.fip.agenticorcha.console.config.ProdAuthGuard}
 * additionally rejects a blank / published-dev-default / too-short value.
 * Dev profile falls back to {@code dev-internal-123} so local dev works out
 * of the box — that value is in the repository, so it must never reach prod.
 *
 * <p>An empty token is logged at WARN at boot — the interceptor then
 * silently skips the header, so any write/admin call lands as 401 on fip
 * (see {@code InternalTokenInterceptor}).
 */
@Slf4j
@Component
public class FipInternalTokenProvider {

    private final String token;

    public FipInternalTokenProvider(@Value("${agenticorcha.fip.api-token:}") String token) {
        this.token = token == null ? "" : token;
    }

    @PostConstruct
    void warnIfMissing() {
        if (token.isBlank()) {
            log.warn("agenticorcha.fip.api-token is blank; write/admin calls to fip will be rejected (401). "
                    + "Set AGENTICORCHA_FIP_API_TOKEN env, or activate a profile that provides a default.");
        }
    }

    public String currentToken() {
        return token;
    }
}
