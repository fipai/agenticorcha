package com.fip.agenticorcha.console.integration.fip;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * direct-llm 应答解析的契约测试。
 *
 * <p>这些用例盯的是**真实线上帧格式**上最容易被写错的几处：
 * 裸 JSON 帧（正常路径没有 {@code data:} 前缀）、{@code data:} 前缀帧（错误路径才有）、
 * 以及分类顺序 —— 「模型未配置」那条路径照样会吐一个 end 帧，
 * 所以它必须排在「没有 token 上报」之前判，否则错误码会说谎。
 */
class DirectLlmChatClientTest {

    private static final String START = "{\"type\":\"start\",\"feedback_id\":\"c1#q1\",\"question_id\":\"q1\",\"conversation_id\":\"c1\"}";

    /** direct-llm 现在要求内部令牌 —— 请求必须带上它。 */
    private static final String INTERNAL_TOKEN = "0123456789abcdef0123456789abcdef";

    private RestTemplate rest;
    private MockRestServiceServer server;
    private DirectLlmChatClient client;

    @BeforeEach
    void setUp() {
        InternalTokenInterceptor tokenInterceptor =
                new InternalTokenInterceptor(new FipInternalTokenProvider(INTERNAL_TOKEN));
        rest = new RestTemplateBuilder()
                .rootUri("http://localhost:7998")
                .additionalInterceptors(tokenInterceptor)
                .build();
        server = MockRestServiceServer.createServer(rest);
        client = new DirectLlmChatClient(rest, new ObjectMapper());
    }

    @Test
    void sendsInternalTokenHeader() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andExpect(header(InternalTokenInterceptor.HEADER_INTERNAL_TOKEN, INTERNAL_TOKEN))
                .andRespond(withSuccess(frames(
                        START,
                        "{\"type\":\"generating\",\"content\":\"ok\"}",
                        "{\"type\":\"end\",\"token_total\":{\"deepseek-chat\":1}}"),
                        MediaType.TEXT_EVENT_STREAM));

        client.chat(request());
        server.verify();
    }

    private DirectLlmChatRequest request() {
        return new DirectLlmChatRequest("c1", "c1#q1", "sales-agent", "你是销售助手", "default", "0.7",
                "任务目标：生成日报", 0, 0, 0);
    }

    /** 裸 JSON 帧 + {@code \n\n} 分隔 —— 正常路径的真实形态。 */
    private static String frames(String... frames) {
        return String.join("\n\n", frames);
    }

    @Test
    void parsesBareJsonFramesWithoutDataPrefix() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andExpect(jsonPath("$.agent_data.model_name").value("default"))
                .andExpect(jsonPath("$.agent_data.role_settings").value("你是销售助手"))
                .andExpect(jsonPath("$.agent_data.temperature").value("0.7"))
                .andExpect(jsonPath("$.env.enterpriseId").value(0))
                .andExpect(jsonPath("$.knowledge_base_type").value(2))
                .andExpect(jsonPath("$.user_chats[0].role").value("user"))
                .andExpect(jsonPath("$.user_chats[0].content").value("任务目标：生成日报"))
                .andRespond(withSuccess(frames(
                        START,
                        "{\"type\":\"status\",\"content\":\"正在思考\"}",
                        "{\"type\":\"generating\",\"content\":\"今天\"}",
                        "{\"type\":\"generating\",\"content\":\"销量 12 万\"}",
                        "{\"type\":\"end\",\"token_total\":{\"deepseek-chat\":268}}"),
                        MediaType.TEXT_EVENT_STREAM));

        DirectLlmReply reply = client.chat(request());
        server.verify();

        assertEquals("c1", reply.conversationId());
        assertEquals("q1", reply.questionId());
        assertEquals("今天销量 12 万", reply.reply());
        assertEquals("text", reply.contentType());
        assertEquals(268, reply.tokenTotal().get("deepseek-chat"));
    }

    @Test
    void parsesDataPrefixedFrames() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andRespond(withSuccess("data: " + START + "\n\n"
                                + "data: {\"type\":\"generating\",\"content\":\"你好\"}\n\n"
                                + "data: {\"type\":\"end\",\"token_total\":{\"deepseek-chat\":10}}\n\n",
                        MediaType.TEXT_EVENT_STREAM));

        assertEquals("你好", client.chat(request()).reply());
        server.verify();
    }

    @Test
    void remoteErrorFrameIsReportedAsRemoteError() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andRespond(withSuccess("data: {\"type\":\"error\",\"code\":\"invalid_request\",\"message\":\"字段缺失\"}\n\n",
                        MediaType.TEXT_EVENT_STREAM));

        DirectLlmAgentException ex = assertThrows(DirectLlmAgentException.class, () -> client.chat(request()));
        assertEquals(DirectLlmChatClient.ERROR_CODE_REMOTE_ERROR, ex.getErrorCode());
        server.verify();
    }

    /**
     * 承重用例：「模型未配置」那条路径<b>照样会吐一个 end 帧</b>（只是 token_total 为空）。
     * 所以它必须排在「没有 token 上报」之前判 —— 否则错误码会说成别的原因。
     */
    @Test
    void modelNotConfiguredWinsOverMissingTokenReport() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andRespond(withSuccess(frames(
                        START,
                        "{\"type\":\"generating\",\"content\":\"模型未配置，请联系管理员\"}",
                        "{\"type\":\"end\",\"token_total\":{}}"),
                        MediaType.TEXT_EVENT_STREAM));

        DirectLlmAgentException ex = assertThrows(DirectLlmAgentException.class, () -> client.chat(request()));
        assertEquals(DirectLlmChatClient.ERROR_CODE_NOT_CONFIGURED, ex.getErrorCode());
        server.verify();
    }

    /** 同理：中断文案出现在 generating 帧里，且这条路径也会吐 end 帧。 */
    @Test
    void interruptedWinsOverMissingTokenReport() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andRespond(withSuccess(frames(
                        START,
                        "{\"type\":\"generating\",\"content\":\"本次对话过程发生异常中断，请稍后重试\"}",
                        "{\"type\":\"end\",\"token_total\":{}}"),
                        MediaType.TEXT_EVENT_STREAM));

        DirectLlmAgentException ex = assertThrows(DirectLlmAgentException.class, () -> client.chat(request()));
        assertEquals(DirectLlmChatClient.ERROR_CODE_INTERRUPTED, ex.getErrorCode());
        server.verify();
    }

    @Test
    void mockTokenReportIsRejected() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andRespond(withSuccess(frames(
                        START,
                        "{\"type\":\"generating\",\"content\":\"这是旁路返回的内容\"}",
                        "{\"type\":\"end\",\"token_total\":{\"mock_chat_chars\":42}}"),
                        MediaType.TEXT_EVENT_STREAM));

        DirectLlmAgentException ex = assertThrows(DirectLlmAgentException.class, () -> client.chat(request()));
        assertEquals(DirectLlmChatClient.ERROR_CODE_MOCK_RESPONSE, ex.getErrorCode());
        server.verify();
    }

    @Test
    void missingEndFrameIsReported() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andRespond(withSuccess(frames(
                        START,
                        "{\"type\":\"generating\",\"content\":\"说到一半\"}"),
                        MediaType.TEXT_EVENT_STREAM));

        DirectLlmAgentException ex = assertThrows(DirectLlmAgentException.class, () -> client.chat(request()));
        assertEquals(DirectLlmChatClient.ERROR_CODE_NO_END_FRAME, ex.getErrorCode());
        server.verify();
    }

    @Test
    void missingTokenReportIsReported() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andRespond(withSuccess(frames(
                        START,
                        "{\"type\":\"generating\",\"content\":\"有正文\"}",
                        "{\"type\":\"end\",\"token_total\":{}}"),
                        MediaType.TEXT_EVENT_STREAM));

        DirectLlmAgentException ex = assertThrows(DirectLlmAgentException.class, () -> client.chat(request()));
        assertEquals(DirectLlmChatClient.ERROR_CODE_NO_TOKEN_REPORT, ex.getErrorCode());
        server.verify();
    }

    @Test
    void emptyReplyIsReported() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andRespond(withSuccess(frames(
                        START,
                        "{\"type\":\"end\",\"token_total\":{\"deepseek-chat\":3}}"),
                        MediaType.TEXT_EVENT_STREAM));

        DirectLlmAgentException ex = assertThrows(DirectLlmAgentException.class, () -> client.chat(request()));
        assertEquals(DirectLlmChatClient.ERROR_CODE_EMPTY_REPLY, ex.getErrorCode());
        server.verify();
    }

    @Test
    void invalidJsonFrameIsReported() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andRespond(withSuccess("这不是 JSON\n\n", MediaType.TEXT_EVENT_STREAM));

        DirectLlmAgentException ex = assertThrows(DirectLlmAgentException.class, () -> client.chat(request()));
        assertEquals(DirectLlmChatClient.ERROR_CODE_INVALID_FRAME, ex.getErrorCode());
        server.verify();
    }

    @Test
    void emptyBodyIsReported() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andRespond(withSuccess("", MediaType.TEXT_EVENT_STREAM));

        DirectLlmAgentException ex = assertThrows(DirectLlmAgentException.class, () -> client.chat(request()));
        assertEquals(DirectLlmChatClient.ERROR_CODE_EMPTY_BODY, ex.getErrorCode());
        server.verify();
    }

    @Test
    void httpErrorIsReported() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));

        DirectLlmAgentException ex = assertThrows(DirectLlmAgentException.class, () -> client.chat(request()));
        assertEquals(DirectLlmChatClient.ERROR_CODE_HTTP, ex.getErrorCode());
        server.verify();
    }

    /**
     * 中文不能变乱码。
     *
     * <p>错误路径的 Content-Type 没有 charset，而 {@code StringHttpMessageConverter}
     * 默认按 ISO-8859-1 解 —— 所以客户端按 byte[] 收再手工 UTF-8 解，不能用 String。
     */
    @Test
    void chineseContentSurvivesRoundTrip() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andRespond(withSuccess(frames(
                        START,
                        "{\"type\":\"generating\",\"content\":\"今天销量 12 万元\"}",
                        "{\"type\":\"end\",\"token_total\":{\"deepseek-chat\":268}}"),
                        MediaType.TEXT_EVENT_STREAM));

        assertEquals("今天销量 12 万元", client.chat(request()).reply());
        server.verify();
    }

    @Test
    void requestBodyUsesDirectLlmPydanticAliases() {
        server.expect(requestTo("http://localhost:7998/fast_direct_llm"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.agent_data.role_name").value("sales-agent"))
                .andExpect(jsonPath("$.conversation_id").value("c1"))
                .andExpect(jsonPath("$.feedback_id").value("c1#q1"))
                .andRespond(withSuccess(frames(
                        START,
                        "{\"type\":\"generating\",\"content\":\"ok\"}",
                        "{\"type\":\"end\",\"token_total\":{\"deepseek-chat\":1}}"),
                        MediaType.TEXT_EVENT_STREAM));

        assertTrue(client.chat(request()).reply().equals("ok"));
        server.verify();
    }
}
