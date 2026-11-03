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
class FipChannelClientWireMockTest {

    private static WireMockServer wireMock;

    @Autowired
    private FipChannelClient client;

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
    void listChannelsReturnsParsedListWhenUp() {
        // gateway 的真实形状是分页对象 {"items":[...],"total":n} —— 之前按裸数组打桩，
        // 生产上按数组反序列化会抛 Jackson 错并落进 fallback 变成 502。
        wireMock.stubFor(get(urlEqualTo("/api/v1/channels"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"items\":[{\"id\":\"1\",\"name\":\"slack-main\",\"type\":\"slack\"},"
                                + "{\"id\":\"2\",\"name\":\"webhook-1\",\"type\":\"webhook\"}],\"total\":2}")));

        List<Map<String, Object>> result = client.listChannels();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).get("name")).isEqualTo("slack-main");
        assertThat(result.get(1).get("type")).isEqualTo("webhook");
    }

    @Test
    void listChannelsAcceptsBareArrayShape() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/channels"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":\"1\",\"name\":\"slack-main\",\"type\":\"slack\"}]")));

        List<Map<String, Object>> result = client.listChannels();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).get("name")).isEqualTo("slack-main");
    }

    @Test
    void listChannelsReturnsEmptyWhenGatewayReturnsEmptyPage() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/channels"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"items\":[],\"total\":0}")));

        assertThat(client.listChannels()).isEmpty();
    }

    @Test
    void listChannelsThrowsFipUnreachableWhenUpstreamDown() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/channels"))
                .willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> client.listChannels())
                .isInstanceOf(BizException.class)
                .extracting("code").isEqualTo(ErrorCode.FIP_UNREACHABLE);
    }

    @Test
    void listChannelsReturnsEmptyWhenGatewayReturnsEmptyArray() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/channels"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[]")));

        List<Map<String, Object>> result = client.listChannels();

        assertThat(result).isEmpty();
    }

    @Test
    void getChannelReturnsParsedMapWhenUp() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/channels/c-1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"c-1\",\"name\":\"slack-main\",\"type\":\"slack\","
                                + "\"enabled\":true,\"status\":\"healthy\"}")));

        Map<String, Object> result = client.getChannel("c-1");

        assertThat(result.get("id")).isEqualTo("c-1");
        assertThat(result.get("name")).isEqualTo("slack-main");
        assertThat(result.get("enabled")).isEqualTo(true);
    }

    @Test
    void getChannelRethrows404AsClientError() {
        wireMock.stubFor(get(urlEqualTo("/api/v1/channels/ghost"))
                .willReturn(aResponse().withStatus(404)));

        assertThatThrownBy(() -> client.getChannel("ghost"))
                .isInstanceOf(HttpClientErrorException.NotFound.class);
    }

    @Test
    void createChannelForwardsBodyAndReturnsEcho() {
        wireMock.stubFor(post(urlEqualTo("/api/v1/channels"))
                .withRequestBody(equalToJson(
                        "{\"name\":\"webhook-1\",\"type\":\"webhook\",\"enabled\":true}", true, true))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"cw-99\",\"name\":\"webhook-1\",\"type\":\"webhook\","
                                + "\"enabled\":true,\"status\":\"unknown\"}")));

        Map<String, Object> result = client.createChannel(Map.of(
                "name", "webhook-1",
                "type", "webhook",
                "enabled", true));

        assertThat(result.get("id")).isEqualTo("cw-99");
        assertThat(result.get("name")).isEqualTo("webhook-1");
        assertThat(result.get("status")).isEqualTo("unknown");
    }

    @Test
    void updateChannelForwardsPathAndBody() {
        wireMock.stubFor(put(urlEqualTo("/api/v1/channels/c-1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"c-1\",\"name\":\"slack-main\",\"enabled\":false}")));

        Map<String, Object> result = client.updateChannel("c-1", Map.of("enabled", false));

        assertThat(result.get("id")).isEqualTo("c-1");
        assertThat(result.get("enabled")).isEqualTo(false);
    }

    @Test
    void deleteChannelForwardsPathAndSucceeds() {
        wireMock.stubFor(delete(urlEqualTo("/api/v1/channels/c-1"))
                .willReturn(aResponse().withStatus(200)));

        client.deleteChannel("c-1");
    }

    @Test
    void checkChannelReturnsParsedStatus() {
        wireMock.stubFor(post(urlEqualTo("/api/v1/channels/c-1/check"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"c-1\",\"status\":\"healthy\"}")));

        Map<String, Object> result = client.checkChannel("c-1");

        assertThat(result.get("status")).isEqualTo("healthy");
    }
}
