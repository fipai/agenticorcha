package com.fip.agenticorcha.console.integration.fip;

import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;

import java.util.List;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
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
                "resilience4j.retry.instances.fip-unified.maxAttempts=1",
                "resilience4j.retry.instances.fip-unified.waitDuration=10ms"
        })
class FipMcpClientWireMockTest {

    private static WireMockServer wireMock;

    @Autowired
    private FipMcpClient client;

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
    void listMcpServersReturnsParsedListWhenUp() {
        // gateway 的真实形状是分页对象 {"items":[...],"total":n}。
        wireMock.stubFor(get(urlEqualTo("/api/v1/mcp/servers"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"items\":[{\"id\":\"m-1\",\"name\":\"playwright\",\"transport\":\"stdio\"},"
                                + "{\"id\":\"m-2\",\"name\":\"fetch\",\"transport\":\"sse\"}],\"total\":2}")));

        List<Map<String, Object>> result = client.listMcpServers();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).get("name")).isEqualTo("playwright");
        assertThat(result.get(1).get("transport")).isEqualTo("sse");
    }

    @Test
    void listMcpServersAcceptsBareArrayShape() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/mcp/servers"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":\"m-1\",\"name\":\"playwright\",\"transport\":\"stdio\"}]")));

        List<Map<String, Object>> result = client.listMcpServers();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).get("name")).isEqualTo("playwright");
    }

    @Test
    void listMcpServersReturnsEmptyWhenGatewayReturnsEmptyPage() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/mcp/servers"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"items\":[],\"total\":0}")));

        assertThat(client.listMcpServers()).isEmpty();
    }

    @Test
    void listMcpServersThrowsFipUnreachableWhenUpstreamDown() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/mcp/servers"))
                .willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> client.listMcpServers())
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.FIP_UNREACHABLE);
    }

    @Test
    void listMcpServersReturnsEmptyWhenGatewayReturnsEmptyArray() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/mcp/servers"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[]")));

        List<Map<String, Object>> result = client.listMcpServers();

        assertThat(result).isEmpty();
    }

    @Test
    void getMcpServerReturnsParsedMapWhenUp() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/mcp/servers/m-1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"m-1\",\"name\":\"playwright\",\"transport\":\"stdio\","
                                + "\"enabled\":true,\"status\":\"healthy\"}")));

        Map<String, Object> result = client.getMcpServer("m-1");

        assertThat(result.get("id")).isEqualTo("m-1");
        assertThat(result.get("name")).isEqualTo("playwright");
        assertThat(result.get("enabled")).isEqualTo(true);
    }

    @Test
    void getMcpServerRethrows404AsClientError() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/mcp/servers/ghost"))
                .willReturn(aResponse().withStatus(404)));

        assertThatThrownBy(() -> client.getMcpServer("ghost"))
                .isInstanceOf(HttpClientErrorException.NotFound.class);
    }

    @Test
    void createMcpServerForwardsBodyAndReturnsEcho() {
        wireMock.stubFor(post(urlEqualTo("/api/v1/mcp/servers"))
                .withRequestBody(equalToJson(
                        "{\"name\":\"playwright\",\"transport\":\"stdio\",\"enabled\":true}", true, true))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"m-99\",\"name\":\"playwright\",\"transport\":\"stdio\","
                                + "\"enabled\":true,\"status\":\"unknown\"}")));

        Map<String, Object> result = client.createMcpServer(Map.of(
                "name", "playwright",
                "transport", "stdio",
                "enabled", true));

        assertThat(result.get("id")).isEqualTo("m-99");
        assertThat(result.get("name")).isEqualTo("playwright");
        assertThat(result.get("status")).isEqualTo("unknown");
    }

    @Test
    void updateMcpServerForwardsPathAndBody() {
        wireMock.stubFor(put(urlEqualTo("/api/v1/mcp/servers/m-1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"m-1\",\"name\":\"playwright\",\"enabled\":false}")));

        Map<String, Object> result = client.updateMcpServer("m-1", Map.of("enabled", false));

        assertThat(result.get("id")).isEqualTo("m-1");
        assertThat(result.get("enabled")).isEqualTo(false);
    }

    @Test
    void deleteMcpServerForwardsPathAndSucceeds() {
        wireMock.stubFor(delete(urlEqualTo("/api/v1/mcp/servers/m-1"))
                .willReturn(aResponse().withStatus(200)));

        client.deleteMcpServer("m-1");
    }

    @Test
    void checkMcpServerReturnsParsedStatus() {
        wireMock.stubFor(post(urlEqualTo("/api/v1/mcp/servers/m-1/check"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"m-1\",\"status\":\"healthy\"}")));

        Map<String, Object> result = client.checkMcpServer("m-1");

        assertThat(result.get("status")).isEqualTo("healthy");
    }
}
