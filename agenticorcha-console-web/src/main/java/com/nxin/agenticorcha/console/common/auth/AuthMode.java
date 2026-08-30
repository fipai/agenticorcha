package com.nxin.agenticorcha.console.common.auth;

/**
 * Authentication mode for the running profile.
 *
 * <ul>
 *   <li>{@link #JWT} — production: validate Bearer tokens via {@code JwtAuthFilter}.</li>
 *   <li>{@link #MOCK} — dev only: synthesize a {@link com.nxin.agenticorcha.console.common.principal.UserPrincipal}
 *       from {@code X-Mock-User} headers (no token validation).</li>
 *   <li>{@link #CAS} — legacy upstream CAS gateway; trusted headers populate the principal.</li>
 * </ul>
 *
 * <p>{@code MOCK} is forbidden in {@code prod} by {@code ProdAuthGuard}.
 */
public enum AuthMode {
    JWT,
    MOCK,
    CAS
}