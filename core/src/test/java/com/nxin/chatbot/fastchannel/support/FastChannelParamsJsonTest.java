package com.nxin.chatbot.fastchannel.support;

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
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 基于 {@code test/resources/fastchannel/params.json} 的映射断言（与 cortex 联调样例一致）。
 */
@ExtendWith(MockitoExtension.class)
class FastChannelParamsJsonTest {

    @Mock
    private FunctionDetailDao functionDetailDao;
    @Mock
    private FunctionExternalBindingDao functionExternalBindingDao;

    @InjectMocks
    private FastChannelSkillResolver fastChannelSkillResolver;

    private FastChannelRequestBuilder builder;

    @BeforeEach
    void wireBuilder() {
        builder = FastChannelTestFixtures.createRequestBuilder(fastChannelSkillResolver);
    }

    @Test
    void buildRequestBody_fromParamsJson_matchesCortexContract() {
        FastChannelTestLog.printCase("params.json → /brain/chat 请求体映射");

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
        String token = builder.resolveUserToken(webhookVo.getMsgInput());
        JSONObject body = builder.buildRequestBody(webhookVo, botChannel);

        FastChannelTestLog.printBuiltMapping(webhookVo, botChannel, body, token);

        assertEquals(webhookVo.getMessages().getTitle(), body.getString("message"));
        assertEquals("C060867a9918844e387bf0bba8315cd70", body.getString("conversation_id"));
        assertEquals("1673225", body.getString("user_id"));
        assertTrue(body.getBoolean("thinking"));
        assertEquals("breeding", body.getString("agent_id"));
        assertFalse(body.containsKey("use_kb"));
        assertEquals(1, body.getJSONArray("skills").size());
        assertEquals("perm-2604291636446306701", body.getJSONArray("skills").getString(0));

        System.out.println("[断言] skills=perm-{external_id}，binding_type=2");
    }

    @Test
    void resolveUserToken_fromParamsJson_readsDatasetToken() {
        FastChannelTestLog.printCase("params.json → datasetToken 解析");

        WebhookVo webhookVo = FastChannelTestFixtures.loadParamsWebhookVo();
        String token = builder.resolveUserToken(webhookVo.getMsgInput());

        System.out.println("[返回] datasetToken=" + FastChannelTestLog.maskToken(token));

        assertNotNull(token);
        assertTrue(token.startsWith("eyJ"));
    }

    @Test
    void normalizeEndpoint_cortexHostAndBrainPath() {
        FastChannelTestLog.printCase("cortex endpoint 拼接");

        String endpoint = FastChannelSupport.normalizeEndpoint(
                FastChannelTestFixtures.CORTEX_HOST,
                FastChannelTestFixtures.BRAIN_CHAT_PATH
        );
        System.out.println("[返回] endpoint=" + endpoint);

        assertEquals("https://cortex.nxin.com/brain/chat", endpoint);
    }
}
