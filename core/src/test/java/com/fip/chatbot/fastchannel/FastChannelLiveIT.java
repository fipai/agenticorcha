package com.nxin.chatbot.fastchannel;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.FunctionExternalBindingDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelRequestBuilder;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelSkillResolver;
import com.nxin.chatbot.llm.fastchannel.support.FastChannelSupport;
import com.nxin.chatbot.fastchannel.support.FastChannelTestFixtures;
import com.nxin.chatbot.fastchannel.support.FastChannelTestLog;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.utils.OkHttpUtil;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 可选联调：对 cortex {@code /brain/chat} 发起真实 SSE 请求，打印入参与 SSE 返回。
 * <p>
 * 启用：{@code FAST_CHANNEL_LIVE_TEST=1}；可选 {@code FAST_CHANNEL_TEST_HOST=http://10.226.21.13:8080}。
 * </p>
 */
@Tag("live")
@ExtendWith(MockitoExtension.class)
@EnabledIfEnvironmentVariable(named = "FAST_CHANNEL_LIVE_TEST", matches = "1")
class FastChannelLiveIT {

    @Mock
    private FunctionDetailDao functionDetailDao;
    @Mock
    private FunctionExternalBindingDao functionExternalBindingDao;

    @InjectMocks
    private FastChannelSkillResolver fastChannelSkillResolver;

    private FastChannelRequestBuilder builder;

    @org.junit.jupiter.api.BeforeEach
    void wireBuilder() {
        builder = FastChannelTestFixtures.createRequestBuilder(fastChannelSkillResolver);
    }

    @Test
    void brainChat_cortexStream_printsRequestAndResponse() throws Exception {
        FastChannelTestLog.printCase("联调 SSE（真实 HTTP） host=" + FastChannelTestFixtures.resolveLiveTestHost());

        FunctionDetail detail = new FunctionDetail();
        detail.setId(115L);
        detail.setState(0);
        when(functionDetailDao.selectByPrimaryKey(115L)).thenReturn(detail);

        FunctionExternalBinding binding = new FunctionExternalBinding();
        binding.setExternalId("2604291636446306701");
        when(functionExternalBindingDao.selectActiveListByFunctionIdAndBindingType(
                eq(115L), eq(ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE)))
                .thenReturn(List.of(binding));

        WebhookVo webhookVo = FastChannelTestFixtures.loadParamsWebhookVo();
        BotChannel botChannel = FastChannelTestFixtures.cortexBotChannel();
        String endpoint = FastChannelSupport.normalizeEndpoint(botChannel.getHost(), botChannel.getPath());
        String userToken = builder.resolveUserToken(webhookVo.getMsgInput());
        JSONObject requestBody = builder.buildRequestBody(webhookVo, botChannel);

        assertNotNull(userToken);
        FastChannelTestLog.printBuiltMapping(webhookVo, botChannel, requestBody, userToken);

        OkHttpClient client = OkHttpUtil.getInstance().newBuilder()
                .readTimeout(120, TimeUnit.SECONDS)
                .build();

        Request request = new Request.Builder()
                .url(endpoint)
                .addHeader("Authorization", "Bearer " + userToken)
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept", "text/event-stream")
                .post(RequestBody.create(requestBody.toJSONString(), MediaType.parse("application/json")))
                .build();

        boolean sawPayload = false;
        boolean sawDone = false;
        StringBuilder deltas = new StringBuilder();
        JSONObject extra = new JSONObject();
        int chunkIndex = 0;

        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errBody = response.body() == null ? "" : response.body().string();
                FastChannelTestLog.printHttpError(response.code(), errBody);
                assumeTrue(false, "upstream HTTP " + response.code() + "，跳过联调: " + abbreviate(errBody, 200));
            }
            System.out.println("[返回] HTTP " + response.code() + " Content-Type=" + response.header("Content-Type"));

            ResponseBody body = Objects.requireNonNull(response.body());
            String line;
            while ((line = body.source().readUtf8Line()) != null) {
                String dataLine = extractDataLine(line);
                if (dataLine == null) {
                    continue;
                }
                if ("[DONE]".equals(dataLine)) {
                    FastChannelTestLog.printSseChunk(++chunkIndex, "[DONE]");
                    sawDone = true;
                    break;
                }
                FastChannelTestLog.printSseChunk(++chunkIndex, dataLine);

                JSONObject chunk = JSONObject.parseObject(dataLine);
                if (chunk.containsKey("conversation_id")) {
                    extra.put("brain_conversation_id", chunk.getString("conversation_id"));
                    sawPayload = true;
                }
                String delta = chunk.getString("delta");
                if (delta != null && !delta.isEmpty()) {
                    deltas.append(delta);
                    sawPayload = true;
                }
                if (chunk.containsKey("reasoning")) {
                    extra.put("reasoning_last", chunk.getString("reasoning"));
                }
                if (chunk.containsKey("citation")) {
                    extra.put("citation", chunk.get("citation"));
                }
                if (chunk.containsKey("trust")) {
                    extra.put("trust", chunk.get("trust"));
                }
                if (chunk.containsKey("followups")) {
                    extra.put("followups", chunk.get("followups"));
                }
            }
        } catch (java.net.ConnectException ex) {
            System.out.println("[返回] 连接失败: " + ex.getMessage());
            assumeTrue(false, "无法连接 " + endpoint + "，请确认 VPN/内网与服务已启动");
        }

        FastChannelTestLog.printSseSummary(deltas.toString(), sawDone, extra);

        assertTrue(sawPayload || !deltas.isEmpty(), "SSE 应包含 conversation_id 或 delta");
        assertTrue(sawDone, "SSE 应以 [DONE] 结束");
        assertFalse(deltas.toString().isBlank(), "应答正文不应为空");
    }

    private static String extractDataLine(String rawLine) {
        if (rawLine == null) {
            return null;
        }
        String line = rawLine.trim();
        if (line.isEmpty() || !line.startsWith("data:")) {
            return null;
        }
        return line.substring(5).trim();
    }

    private static String abbreviate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text == null ? "" : text;
        }
        return text.substring(0, maxLen) + "...";
    }
}
