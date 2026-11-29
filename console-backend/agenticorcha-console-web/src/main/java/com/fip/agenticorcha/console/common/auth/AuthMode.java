package com.fip.agenticorcha.console.common.auth;

/**
 * Authentication mode for the running profile.
 *
 * <ul>
 *   <li>{@link #JWT} — the only production mode: validate Bearer tokens via
 *       {@code JwtAuthFilter}.</li>
 *   <li>{@link #MOCK} — dev only: synthesize a
 *       {@link com.fip.agenticorcha.console.common.principal.UserPrincipal} from
 *       {@code X-Mock-User} headers (no token validation).</li>
 * </ul>
 *
 * <p>{@code MOCK} is forbidden in {@code prod} by {@code ProdAuthGuard}, and
 * everywhere else it needs an explicit {@code agenticorcha.auth.mock.enabled=true}
 * opt-in ({@code AuthModeGuard}).
 *
 * <p>There used to be a third value, {@code CAS}, documented as "legacy upstream
 * CAS gateway; trusted headers populate the principal". That description was
 * false: no code branch ever read it, {@code JwtAuthFilter} only short-circuits
 * on {@code MOCK}, so {@code CAS} behaved exactly like {@code JWT} while
 * <em>reading</em> like "trust the upstream headers". A name that promises a
 * trust model the code does not implement is a trap for the next reader — it is
 * gone as of 2026-11-11.
 */
public enum AuthMode {
    JWT,
    MOCK
}
