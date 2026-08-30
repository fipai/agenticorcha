package com.nxin.chatbot.llm;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.conversation.enums.ConversationType;
import com.nxin.chatbot.conversation.enums.MessageChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.service.AsyncDigitalHumanService;
import com.nxin.chatbot.digital.service.DigitalHumanChannelService;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.digital.service.function.FunctionAIBrainService;
import com.nxin.chatbot.digital.service.function.FunctionDetailService;
import com.nxin.chatbot.digital.service.function.FunctionPortalCreateService;
import com.nxin.chatbot.digital.service.function.FunctionSkillService;
import com.nxin.chatbot.llm.enums.ChannelRouteReason;
import com.nxin.chatbot.llm.service.channel.AnswerChannel;
import com.nxin.chatbot.llm.support.SkillChannelRouteSupport;
import com.nxin.chatbot.llm.support.SkillRouteEnrichmentSupport;
import com.nxin.chatbot.rasa.vo.Messages;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 设计文档 §11 测试矩阵（15 条）— Factory 端到端选路。
 */
@ExtendWith(MockitoExtension.class)
class LLMChannelFactoryChannelRoutingTest {

    private static final long SESSION_HUMAN_ID = 10L;
    private static final long SESSION_DEFAULT_BOT = 101L;
    private static final long AT_HUMAN_ID = 20L;
    private static final long AT_DEFAULT_BOT = 201L;
    private static final long CLIENT_CHANNEL_BOT = 205L;
    private static final long SKILL_CHANNEL_BOT = 300L;
    private static final long CREATE_SKILL_CHANNEL_BOT = 400L;
    private static final long CREATE_SKILL_ID = 99L;
    private static final long AT_SKILL_ID = 50L;

    @Mock
    private RedisCache redisCache;
    @Mock
    private DigitalHumanService digitalHumanService;
    @Mock
    private BotChannelService botChannelService;
    @Mock
    private AsyncDigitalHumanService asyncDigitalHumanService;
    @Mock
    private FunctionDetailService functionDetailService;
    @Mock
    private AnswerChannel answerChannel;
    @Mock
    private FunctionSkillService functionSkillService;
    @Mock
    private FunctionAIBrainService functionAIBrainService;
    @Mock
    private DigitalHumanChannelService digitalHumanChannelService;
    @Mock
    private FunctionPortalCreateService functionPortalCreateService;

    private LLMChannelFactory llmChannelFactory;

    private DigitalHuman sessionHuman;
    private DigitalHuman atHuman;
    private BotChannel sessionDefaultChannel;
    private BotChannel atDefaultChannel;
    private BotChannel clientChannel;
    private BotChannel skillChannel;
    private BotChannel createSkillChannel;

    @BeforeEach
    void setUp() {
        SkillChannelRouteSupport skillChannelRouteSupport = new SkillChannelRouteSupport(
                botChannelService, digitalHumanService, digitalHumanChannelService);
        SkillRouteEnrichmentSupport skillRouteEnrichmentSupport = new SkillRouteEnrichmentSupport(
                redisCache, functionSkillService);

        llmChannelFactory = new LLMChannelFactory();
        ReflectionTestUtils.setField(llmChannelFactory, "redisCache", redisCache);
        ReflectionTestUtils.setField(llmChannelFactory, "digitalHumanService", digitalHumanService);
        ReflectionTestUtils.setField(llmChannelFactory, "botChannelService", botChannelService);
        ReflectionTestUtils.setField(llmChannelFactory, "asyncDigitalHumanService", asyncDigitalHumanService);
        ReflectionTestUtils.setField(llmChannelFactory, "functionDetailService", functionDetailService);
        ReflectionTestUtils.setField(llmChannelFactory, "answerChannel", answerChannel);
        ReflectionTestUtils.setField(llmChannelFactory, "functionAIBrainService", functionAIBrainService);
        ReflectionTestUtils.setField(llmChannelFactory, "digitalHumanChannelService", digitalHumanChannelService);
        ReflectionTestUtils.setField(llmChannelFactory, "functionPortalCreateService", functionPortalCreateService);
        ReflectionTestUtils.setField(llmChannelFactory, "skillChannelRouteSupport", skillChannelRouteSupport);
        ReflectionTestUtils.setField(llmChannelFactory, "skillRouteEnrichmentSupport", skillRouteEnrichmentSupport);

        sessionHuman = human(SESSION_HUMAN_ID, "dh001", SESSION_DEFAULT_BOT);
        atHuman = human(AT_HUMAN_ID, "dh002", AT_DEFAULT_BOT);
        sessionDefaultChannel = channel(SESSION_DEFAULT_BOT, "会话默认");
        atDefaultChannel = channel(AT_DEFAULT_BOT, "@数字人默认");
        clientChannel = channel(CLIENT_CHANNEL_BOT, "显式通道");
        skillChannel = channel(SKILL_CHANNEL_BOT, "技能通道");
        createSkillChannel = channel(CREATE_SKILL_CHANNEL_BOT, "创建技能通道");
    }

    @Test
    @DisplayName("矩阵#1: 无 msgInput → 会话数字人默认")
    void matrix01_noMsgInputUsesSessionDefault() {
        stubSessionHumanLoaded();
        when(botChannelService.getBotChannelCache(SESSION_DEFAULT_BOT)).thenReturn(sessionDefaultChannel);

        WebhookVo webhookVo = buildWebhook(null);
        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertNotNull(result.getBotChannel());
        assertEquals(SESSION_DEFAULT_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.HUMAN_DEFAULT.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("矩阵#2: ai_brain + createSkill 有 channel_id → 创建技能通道")
    void matrix02_createSkillUsesTemplateChannel() {
        stubSessionHumanLoaded();
        when(functionPortalCreateService.resolveCreateSkillSkillId(org.mockito.ArgumentMatchers.any()))
            .thenReturn(CREATE_SKILL_ID);
        FunctionDetail template = skill(CREATE_SKILL_ID, CREATE_SKILL_CHANNEL_BOT, 0L, "create_tpl");
        when(functionDetailService.selectById(CREATE_SKILL_ID)).thenReturn(template);
        when(botChannelService.getBotChannelCache(CREATE_SKILL_CHANNEL_BOT)).thenReturn(createSkillChannel);

        String msg = "{\"sourceKey\":\"ai_brain\",\"createSkill\":true}";
        WebhookVo webhookVo = buildWebhook(msg);
        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertNotNull(result.getBotChannel());
        assertEquals(CREATE_SKILL_CHANNEL_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.SKILL_AT_SKILL_ID.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("矩阵#3: ai_brain + atSkillId + channelId 已绑定 → channelId")
    void matrix03_aiBrainPrefersBoundClientChannelId() {
        stubSessionHumanLoaded();
        stubAtSkill(skill(AT_SKILL_ID, SKILL_CHANNEL_BOT, 0L, "skill_a"));
        when(digitalHumanChannelService.isBound(SESSION_HUMAN_ID, CLIENT_CHANNEL_BOT)).thenReturn(true);
        when(botChannelService.getBotChannelCache(CLIENT_CHANNEL_BOT)).thenReturn(clientChannel);

        String msg = "{\"sourceKey\":\"ai_brain\",\"atSkillId\":\"50\",\"channelId\":205}";
        WebhookVo webhookVo = buildWebhook(msg);
        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertEquals(CLIENT_CHANNEL_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.MSG_CHANNEL_ID.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("矩阵#4: ai_brain + atSkillId，无 channelId，skill 有 channel_id → 技能通道")
    void matrix04_aiBrainUsesSkillChannelWhenNoClientChannelId() {
        stubSessionHumanLoaded();
        stubAtSkill(skill(AT_SKILL_ID, SKILL_CHANNEL_BOT, 0L, "skill_a"));
        when(botChannelService.getBotChannelCache(SKILL_CHANNEL_BOT)).thenReturn(skillChannel);

        String msg = "{\"sourceKey\":\"ai_brain\",\"atSkillId\":\"50\"}";
        WebhookVo webhookVo = buildWebhook(msg);
        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertEquals(SKILL_CHANNEL_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.SKILL_AT_SKILL_ID.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("矩阵#5: ai_brain + atSkillId，无 channelId，skill 无 channel_id → curHuman 默认")
    void matrix05_aiBrainFallsBackToCurHumanDefault() {
        stubSessionHumanLoaded();
        stubAtSkill(skill(AT_SKILL_ID, 0L, 0L, "skill_a"));
        when(botChannelService.getBotChannelCache(SESSION_DEFAULT_BOT)).thenReturn(sessionDefaultChannel);

        String msg = "{\"sourceKey\":\"ai_brain\",\"atSkillId\":\"50\"}";
        WebhookVo webhookVo = buildWebhook(msg);
        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertEquals(SESSION_DEFAULT_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.HUMAN_DEFAULT.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("矩阵#6: ai_brain + humanCode + channelId → 先切 curHuman 再序 2")
    void matrix06_aiBrainHumanCodeThenBoundChannelId() {
        stubSessionHumanLoaded();
        stubAtSkill(skill(AT_SKILL_ID, SKILL_CHANNEL_BOT, 0L, "skill_a"));
        when(digitalHumanService.getPortalDigitalHumanByCode("dh002")).thenReturn(atHuman);
        when(digitalHumanChannelService.isBound(AT_HUMAN_ID, CLIENT_CHANNEL_BOT)).thenReturn(true);
        when(botChannelService.getBotChannelCache(CLIENT_CHANNEL_BOT)).thenReturn(clientChannel);

        String msg = "{\"sourceKey\":\"ai_brain\",\"atSkillId\":\"50\",\"humanCode\":\"dh002\",\"channelId\":205}";
        WebhookVo webhookVo = buildWebhook(msg);
        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertEquals(CLIENT_CHANNEL_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.MSG_CHANNEL_ID.getCode(), webhookVo.getChannelRouteReason());
        assertEquals("dh002", result.getDigitalHuman().getCode());
    }

    @Test
    @DisplayName("矩阵#7: functionCode + skill.channel_id → 技能通道")
    void matrix07_functionCodeUsesSkillChannel() {
        stubSessionHumanLoaded();
        FunctionDetail skill = skill(AT_SKILL_ID, SKILL_CHANNEL_BOT, 0L, "fn_skill");
        when(functionDetailService.selectByCode("fn_skill")).thenReturn(skill);
        when(botChannelService.getBotChannelCache(SKILL_CHANNEL_BOT)).thenReturn(skillChannel);

        String msg = "{\"functionCode\":\"fn_skill\"}";
        WebhookVo webhookVo = buildWebhook(msg);
        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertEquals(SKILL_CHANNEL_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.SKILL_FUNCTION_CODE.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("矩阵#8: functionCode，无 channel_id，有 channelId → channelId")
    void matrix08_functionCodeUsesClientChannelId() {
        stubSessionHumanLoaded();
        FunctionDetail skill = skill(AT_SKILL_ID, 0L, 0L, "fn_skill");
        when(functionDetailService.selectByCode("fn_skill")).thenReturn(skill);
        when(digitalHumanChannelService.isBound(SESSION_HUMAN_ID, CLIENT_CHANNEL_BOT)).thenReturn(true);
        when(botChannelService.getBotChannelCache(CLIENT_CHANNEL_BOT)).thenReturn(clientChannel);

        String msg = "{\"functionCode\":\"fn_skill\",\"channelId\":205}";
        WebhookVo webhookVo = buildWebhook(msg);
        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertEquals(CLIENT_CHANNEL_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.MSG_CHANNEL_ID.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("矩阵#9: functionCode，无 channel_id，无 channelId → curHuman 默认")
    void matrix09_functionCodeFallsBackToCurHumanDefault() {
        stubSessionHumanLoaded();
        FunctionDetail skill = skill(AT_SKILL_ID, 0L, 0L, "fn_skill");
        when(functionDetailService.selectByCode("fn_skill")).thenReturn(skill);
        when(botChannelService.getBotChannelCache(SESSION_DEFAULT_BOT)).thenReturn(sessionDefaultChannel);

        String msg = "{\"functionCode\":\"fn_skill\"}";
        WebhookVo webhookVo = buildWebhook(msg);
        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertEquals(SESSION_DEFAULT_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.HUMAN_DEFAULT.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("矩阵#10: functionCode，skill 有 human_id 无 channel_id → 不用 human_id，走默认")
    void matrix10_functionCodeIgnoresSkillHumanId() {
        stubSessionHumanLoaded();
        FunctionDetail skill = skill(AT_SKILL_ID, 0L, AT_HUMAN_ID, "fn_skill");
        when(functionDetailService.selectByCode("fn_skill")).thenReturn(skill);
        when(botChannelService.getBotChannelCache(SESSION_DEFAULT_BOT)).thenReturn(sessionDefaultChannel);

        String msg = "{\"functionCode\":\"fn_skill\"}";
        WebhookVo webhookVo = buildWebhook(msg);
        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertEquals(SESSION_DEFAULT_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.HUMAN_DEFAULT.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("矩阵#11: 定时任务 + atSkillId，skill 有 channel_id → 技能通道")
    void matrix11_scheduleTaskUsesSkillChannel() {
        stubSessionHumanLoaded();
        FunctionDetail skill = skill(88L, SKILL_CHANNEL_BOT, 0L, "sched_skill");
        when(functionDetailService.selectById(88L)).thenReturn(skill);
        when(botChannelService.getBotChannelCache(SKILL_CHANNEL_BOT)).thenReturn(skillChannel);

        WebhookVo webhookVo = buildWebhook("{\"sourceKey\":\"ai_brain\",\"atSkillId\":\"88\"}");
        webhookVo.setConversationType(ConversationType.TASK.getCode());

        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertEquals(SKILL_CHANNEL_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.SKILL_AT_SKILL_ID.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("矩阵#12: 定时任务无技能 → 数字人默认通道")
    void matrix12_scheduleTaskWithoutSkillUsesHumanDefault() {
        stubSessionHumanLoaded();
        when(botChannelService.getBotChannelCache(SESSION_DEFAULT_BOT)).thenReturn(sessionDefaultChannel);

        WebhookVo webhookVo = buildWebhook("{\"query\":\"每日鼓励\",\"deepThinking\":0,\"searchType\":0}");
        webhookVo.setConversationType(ConversationType.TASK.getCode());

        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertNotNull(result.getBotChannel());
        assertEquals(SESSION_DEFAULT_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.HUMAN_DEFAULT.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("矩阵#13: 定时任务 + atSkillId，skill 无 channel_id → 报错，不用数字人默认")
    void matrix13_scheduleTaskFailsWhenSkillHasNoChannel() {
        stubSessionHumanLoaded();
        FunctionDetail skill = skill(88L, 0L, 0L, "sched_skill");
        skill.setName("定时技能");
        when(functionDetailService.selectById(88L)).thenReturn(skill);

        WebhookVo webhookVo = buildWebhook("{\"sourceKey\":\"ai_brain\",\"atSkillId\":\"88\"}");
        webhookVo.setConversationType(ConversationType.TASK.getCode());

        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertNull(result.getChannel());
        assertTrue(result.getText().contains("未绑定通道"));
    }

    @Test
    @DisplayName("矩阵#14: 仅 channelId，已绑定 → channelId")
    void matrix14_standaloneBoundChannelId() {
        stubSessionHumanLoaded();
        when(digitalHumanChannelService.isBound(SESSION_HUMAN_ID, CLIENT_CHANNEL_BOT)).thenReturn(true);
        when(botChannelService.getBotChannelCache(CLIENT_CHANNEL_BOT)).thenReturn(clientChannel);

        WebhookVo webhookVo = buildWebhook("{\"channelId\":205}");
        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertEquals(CLIENT_CHANNEL_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.MSG_CHANNEL_ID.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("矩阵#15: 仅 channelId，未绑定 → 降级 curHuman 默认")
    void matrix15_standaloneChannelIdFallbackToDefault() {
        stubSessionHumanLoaded();
        when(digitalHumanChannelService.isBound(SESSION_HUMAN_ID, 999L)).thenReturn(false);
        when(botChannelService.getBotChannelCache(SESSION_DEFAULT_BOT)).thenReturn(sessionDefaultChannel);

        WebhookVo webhookVo = buildWebhook("{\"channelId\":999}");
        LLMChannelAndData result = llmChannelFactory.createLLMChannel(webhookVo);

        assertEquals(SESSION_DEFAULT_BOT, result.getBotChannel().getBotId());
        assertEquals(ChannelRouteReason.MSG_CHANNEL_ID_FALLBACK.getCode(), webhookVo.getChannelRouteReason());
    }

    @Test
    @DisplayName("前置校验: 会话数字人未配置默认通道时直接失败")
    void shouldFailWhenNoDefaultChannelConfigured() {
        sessionHuman.setBotId(null);
        when(digitalHumanService.getDigitalHumanCacheByAccountId(703L)).thenReturn(sessionHuman);
        when(digitalHumanChannelService.resolveDefaultBotId(SESSION_HUMAN_ID, null)).thenReturn(null);

        LLMChannelAndData result = llmChannelFactory.createLLMChannel(buildWebhook(null));

        assertNull(result.getChannel());
        assertTrue(result.getText().contains("未配置通道"));
    }

    private void stubSessionHumanLoaded() {
        when(digitalHumanService.getDigitalHumanCacheByAccountId(703L)).thenReturn(sessionHuman);
        when(digitalHumanChannelService.resolveDefaultBotId(SESSION_HUMAN_ID, SESSION_DEFAULT_BOT))
                .thenReturn(SESSION_DEFAULT_BOT);
    }

    private void stubAtSkill(FunctionDetail skill) {
        when(functionDetailService.selectById(AT_SKILL_ID)).thenReturn(skill);
    }

    private WebhookVo buildWebhook(String msgInput) {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setType(1);
        webhookVo.setCode("703");
        webhookVo.setBoId("1673225");
        webhookVo.setGroupId("957088881000000");
        webhookVo.setMessageChannel(MessageChannel.CHAT_BOT.getCode());
        webhookVo.setQuestionId("q1");
        webhookVo.setMessageRound("round-1");
        Messages messages = new Messages();
        messages.setTitle("你好");
        webhookVo.setMessages(messages);
        webhookVo.setMsgInput(msgInput);
        return webhookVo;
    }

    private static DigitalHuman human(long id, String code, long botId) {
        DigitalHuman human = new DigitalHuman();
        human.setId(id);
        human.setCode(code);
        human.setBotId(botId);
        human.setCaptionShow(true);
        return human;
    }

    private static BotChannel channel(long botId, String name) {
        BotChannel ch = new BotChannel();
        ch.setBotId(botId);
        ch.setRoleType((byte) 0);
        ch.setName(name);
        return ch;
    }

    private static FunctionDetail skill(long id, long channelId, long humanId, String code) {
        FunctionDetail skill = new FunctionDetail();
        skill.setId(id);
        skill.setChannelId(channelId);
        skill.setHumanId(humanId);
        skill.setCode(code);
        skill.setName(code);
        return skill;
    }
}
