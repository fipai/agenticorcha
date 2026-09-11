package com.fip.agenticorcha.console.integration.fip;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.List;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(classes = FipIntegrationTestApp.class,
        properties = {
                "spring.http.client.factory=jdk",
                "spring.autoconfigure.exclude=" +
                        "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration," +
                        "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration," +
                        "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration," +
                        "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration," +
                        "org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration," +
                        "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration," +
                        "org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration," +
                        "org.springframework.boot.actuate.autoconfigure.security.servlet.ManagementWebSecurityAutoConfiguration," +
                        "org.jasig.cas.client.boot.autoconfigure.CasAutoConfiguration",
                "agenticorcha.fip.api-token=test-internal-token",
                "agenticorcha.fip.connect-timeout-ms=1000",
                "agenticorcha.fip.read-timeout-ms=1000",
                "resilience4j.circuitbreaker.instances.fip-agent.slidingWindowSize=4",
                "resilience4j.circuitbreaker.instances.fip-agent.failureRateThreshold=50",
                "resilience4j.circuitbreaker.instances.fip-agent.minimumNumberOfCalls=2",
                "resilience4j.retry.instances.fip-agent.maxAttempts=1",
                "resilience4j.retry.instances.fip-agent.waitDuration=10ms"
        })
class FipAgentClientWireMockTest {

    private static WireMockServer wireMock;

    @Autowired
    private FipAgentClient client;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @DynamicPropertySource
    static void overrideFipBaseUrl(DynamicPropertyRegistry registry) {
        wireMock = new WireMockServer(0);
        wireMock.start();
        registry.add("agenticorcha.fip.agent-base-url", () -> "http://localhost:" + wireMock.port());
        registry.add("agenticorcha.fip.unified-base-url", () -> "http://localhost:" + wireMock.port());
        registry.add("agenticorcha.fip.directllm-base-url", () -> "http://localhost:" + wireMock.port());
    }

    @BeforeEach
    void resetStubs() {
        wireMock.resetAll();
        CircuitBreaker breaker = circuitBreakerRegistry.circuitBreaker("fip-agent");
        breaker.reset();
    }

    @Test
    void listAgentsReturnsParsedListWhenUp() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/agents"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":\"a1\",\"name\":\"alpha\"},{\"id\":\"a2\",\"name\":\"beta\"}]")));

        List<Map<String, Object>> result = client.listAgents();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).get("id")).isEqualTo("a1");
        assertThat(result.get(1).get("name")).isEqualTo("beta");
    }

    @Test
    void listAgentsThrowsFipUnreachableWhenFipDown() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/agents"))
                .willReturn(aResponse().withStatus(502)));

        assertThatThrownBy(() -> client.listAgents())
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.FIP_UNREACHABLE);
    }

    @Test
    void circuitBreakerOpensAfterRepeatedFailures() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/agents"))
                .willReturn(aResponse().withStatus(500)));

        // Trip the circuit: minimumNumberOfCalls=2 + failureRateThreshold=50
        for (int i = 0; i < 4; i++) {
            try {
                client.listAgents();
            } catch (BizException ignored) {
                // expected while circuit is still trying
            }
        }

        // After enough failures, circuit should be OPEN and subsequent calls short-circuit
        // with CallNotPermittedException, which the fallback still maps to FIP_UNREACHABLE.
        assertThatThrownBy(() -> client.listAgents())
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.FIP_UNREACHABLE);
    }
}
