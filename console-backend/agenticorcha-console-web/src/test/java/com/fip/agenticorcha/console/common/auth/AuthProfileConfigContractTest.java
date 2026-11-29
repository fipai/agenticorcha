package com.fip.agenticorcha.console.common.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/**
 * Contract test for the <em>configuration defaults</em> of every auth profile.
 *
 * <p>{@link AuthModeGuardTest} pins the <em>behaviour</em> (MOCK without an
 * explicit opt-in refuses to start). This pins the <em>configuration</em> that
 * decides whether that behaviour is ever reachable.
 *
 * <p>Why the assertions read raw YAML values instead of Spring properties:
 * {@code ${AGENTICORCHA_AUTH_MOCK_ENABLED:false}} resolves against the OS
 * environment <em>before</em> the YAML default, so in a test JVM that exports
 * the variable the resolved value is {@code true} and a
 * {@code @SpringBootTest} assertion would silently prove nothing. The literal
 * text is the thing we actually want to hold still.
 *
 * <p>The gap this guards against is real: {@code application-dev.yml} used to
 * hard-code {@code mock.enabled: true}, so any deployment that fell through to
 * the {@code dev} profile — a typo in {@code SPRING_PROFILES_ACTIVE}, or a
 * missing one entirely — silently became MOCK, where identity, roles and
 * tenant all come from client request headers.
 */
class AuthProfileConfigContractTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("^\\$\\{([A-Za-z_][A-Za-z0-9_]*):(.*)\\}$");

    /** Profiles that ship in the production jar, plus the test profile from the test classpath. */
    private static final List<String> PROFILES = List.of(
            "application.yml",
            "application-dev.yml",
            "application-pre.yml",
            "application-prod.yml",
            "application-test.yml");

    private static String raw(String resource, String key) throws IOException {
        List<PropertySource<?>> sources =
                new YamlPropertySourceLoader().load(resource, new ClassPathResource(resource));
        assertThat(sources).as("no YAML document found in %s", resource).isNotEmpty();
        Object value = sources.get(0).getProperty(key);
        return value == null ? null : String.valueOf(value);
    }

    /** Returns the default part of a {@code ${NAME:default}} placeholder, or null when it is not one. */
    private static String placeholderDefault(String raw) {
        if (raw == null) {
            return null;
        }
        Matcher m = PLACEHOLDER.matcher(raw);
        return m.matches() ? m.group(2) : null;
    }

    private static String placeholderName(String raw) {
        if (raw == null) {
            return null;
        }
        Matcher m = PLACEHOLDER.matcher(raw);
        return m.matches() ? m.group(1) : null;
    }

    @Test
    @DisplayName("application.yml declares the auth mode with no default — a missing mode fails fast")
    void baseProfileHasNoDefaultAuthMode() throws IOException {
        String mode = raw("application.yml", "agenticorcha.auth.mode");
        assertThat(mode).isEqualTo("${AGENTICORCHA_AUTH_MODE:}");
        assertThat(placeholderName(mode)).isEqualTo("AGENTICORCHA_AUTH_MODE");
        assertThat(placeholderDefault(mode)).as("auth mode must have no default").isEmpty();
    }

    @Test
    @DisplayName("application.yml keeps the mock opt-in default off")
    void baseProfileKeepsMockOptInOff() throws IOException {
        String enabled = raw("application.yml", "agenticorcha.auth.mock.enabled");
        assertThat(enabled).isEqualTo("${AGENTICORCHA_AUTH_MOCK_ENABLED:false}");
        assertThat(placeholderDefault(enabled)).isEqualTo("false");
    }

    @Test
    @DisplayName("dev profile no longer hard-codes mock.enabled=true — falling through to dev is not an opt-in")
    void devProfileRequiresExplicitMockOptIn() throws IOException {
        assertThat(raw("application-dev.yml", "agenticorcha.auth.mode")).isEqualTo("MOCK");

        String enabled = raw("application-dev.yml", "agenticorcha.auth.mock.enabled");
        assertThat(placeholderName(enabled)).isEqualTo("AGENTICORCHA_AUTH_MOCK_ENABLED");
        assertThat(placeholderDefault(enabled))
                .as("dev profile must not enable MOCK implicitly")
                .isEqualTo("false");
    }

    @Test
    @DisplayName("pre and prod profiles pin JWT with the mock switch off")
    void preAndProdPinJwt() throws IOException {
        for (String profile : List.of("application-pre.yml", "application-prod.yml")) {
            assertThat(raw(profile, "agenticorcha.auth.mode")).as(profile).isEqualTo("JWT");
            assertThat(raw(profile, "agenticorcha.auth.mock.enabled")).as(profile).isEqualTo("false");
        }
    }

    @Test
    @DisplayName("test profile keeps its explicit MOCK declaration")
    void testProfileKeepsExplicitMock() throws IOException {
        assertThat(raw("application-test.yml", "agenticorcha.auth.mode")).isEqualTo("MOCK");
        assertThat(raw("application-test.yml", "agenticorcha.auth.mock.enabled")).isEqualTo("true");
    }

    @Test
    @DisplayName("no shipped profile hard-codes mock.enabled=true except the test profile")
    void noProfileSilentlyEnablesMock() throws IOException {
        for (String profile : PROFILES) {
            if ("application-test.yml".equals(profile)) {
                continue;
            }
            String enabled = raw(profile, "agenticorcha.auth.mock.enabled");
            assertThat(enabled).as("%s must not hard-code true", profile).isNotEqualTo("true");
            assertThat(placeholderDefault(enabled)).as("%s default must not be true", profile).isNotEqualTo("true");
        }
    }
}
