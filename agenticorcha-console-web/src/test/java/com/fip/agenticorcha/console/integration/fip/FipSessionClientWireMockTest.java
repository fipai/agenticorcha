package com.nxin.agenticorcha.console.integration.fip;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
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
                "resilience4j.retry.instances.fip-agent.maxAttempts=1",
                "resilience4j.retry.instances.fip-agent.waitDuration=10ms"
        })
class FipSessionClientWireMockTest {

    private static WireMockServer wireMock;

    @Autowired
    private FipSessionClient client;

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
    }

    @Test
    void listSessionsReturnsParsedListWhenUp() {
        wireMock.stubFor(get(urlEqualTo("/api/sessions"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":\"s1\"},{\"id\":\"s2\"}]")));

        List<Map<String, Object>> result = client.listSessions();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).get("id")).isEqualTo("s1");
    }

    @Test
    void getSessionDetailReturnsParsedMapWhenUp() {
        wireMock.stubFor(get(urlEqualTo("/api/sessions/detail?sessionId=s-42"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"s-42\",\"agent\":\"a1\",\"messages\":[]}")));

        Map<String, Object> result = client.getSessionDetail("s-42");

        assertThat(result.get("id")).isEqualTo("s-42");
        assertThat(result.get("agent")).isEqualTo("a1");
    }

    @Test
    void listSessionsThrowsFipUnreachableWhenFipDown() {
        wireMock.stubFor(get(urlEqualTo("/api/sessions"))
                .willReturn(aResponse().withStatus(502)));

        assertThatThrownBy(() -> client.listSessions())
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.FIP_UNREACHABLE);
    }
}
