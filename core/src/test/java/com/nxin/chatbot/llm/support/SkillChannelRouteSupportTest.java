package com.nxin.chatbot.llm.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.bot.service.BotChannelService;
import com.nxin.chatbot.conversation.enums.ConversationType;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.service.DigitalHumanChannelService;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.llm.enums.ChannelRouteReason;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SkillChannelRouteSupportTest {

    @Mock
    private BotChannelService botChannelService;
    @Mock
    private DigitalHumanService digitalHumanService;
    @Mock
    private DigitalHumanChannelService digitalHumanChannelService;

    @InjectMocks
    private SkillChannelRouteSupport support;

    private DigitalHuman curHuman;
    private BotChannel clientChannel;
    private BotChannel skillBoundChannel;
    private BotChannel humanDefaultChannel;

    @BeforeEach
    void setUp() {
        curHuman = new DigitalHuman();
        curHuman.setId(10L);
        curHuman.setBotId(101L);

        clientChannel = channel(205L);
        skillBoundChannel = channel(300L);
        humanDefaultChannel = channel(101L);
    }

    @Test
    void aiBrain_shouldPreferClientChannelId() {
        when(digitalHumanChannelService.isBound(10L, 205L)).thenReturn(true);
        when(botChannelService.getBotChannelCache(205L)).thenReturn(clientChannel);

        FunctionDetail skill = skill(50L, 300L, 20L);
        JSONObject msg = JSONObject.parseObject("{\"channelId\":205}");

        var result = support.resolveAiBrain(msg, curHuman, skill);

        Assertions.assertEquals(205L, result.botChannel().getBotId());
        Assertions.assertEquals(ChannelRouteReason.MSG_CHANNEL_ID, result.routeReason());
    }

    @Test
    void aiBrain_shouldUseSkillChannelWhenNoClientChannelId() {
        when(botChannelService.getBotChannelCache(300L)).thenReturn(skillBoundChannel);

        FunctionDetail skill = skill(50L, 300L, 20L);

        var result = support.resolveAiBrain(new JSONObject(), curHuman, skill);

        Assertions.assertEquals(300L, result.botChannel().getBotId());
        Assertions.assertEquals(ChannelRouteReason.SKILL_AT_SKILL_ID, result.routeReason());
    }

    @Test
    void aiBrain_shouldFallbackCurHumanDefaultNotSkillHumanId() {
        when(digitalHumanChannelService.resolveDefaultBotId(10L, 101L)).thenReturn(101L);
        when(botChannelService.getBotChannelCache(101L)).thenReturn(humanDefaultChannel);

        FunctionDetail skill = skill(50L, 0L, 20L);

        var result = support.resolveAiBrain(new JSONObject(), curHuman, skill);

        Assertions.assertEquals(101L, result.botChannel().getBotId());
        Assertions.assertEquals(ChannelRouteReason.HUMAN_DEFAULT, result.routeReason());
    }

    @Test
    void scheduleMode_shouldUseOnlySkillChannelId() {
        when(botChannelService.getBotChannelCache(300L)).thenReturn(skillBoundChannel);

        FunctionDetail skill = skill(50L, 300L, 20L);

        var result = support.resolveSchedule(skill);

        Assertions.assertEquals(300L, result.botChannel().getBotId());
        Assertions.assertEquals(ChannelRouteReason.SKILL_AT_SKILL_ID, result.routeReason());
    }

    @Test
    void scheduleMode_shouldNotFallbackHumanDefaultWhenSkillChannelMissing() {
        FunctionDetail skill = skill(50L, 0L, 20L);

        var result = support.resolveSchedule(skill);

        Assertions.assertNull(result.botChannel());
    }

    @Test
    void functionCodeMode_shouldUseSkillChannel() {
        when(botChannelService.getBotChannelCache(300L)).thenReturn(skillBoundChannel);

        FunctionDetail skill = skill(50L, 300L, 20L);

        var result = support.resolveFunctionCode(new JSONObject(), curHuman, skill);

        Assertions.assertEquals(300L, result.botChannel().getBotId());
        Assertions.assertEquals(ChannelRouteReason.SKILL_FUNCTION_CODE, result.routeReason());
    }

    @Test
    void functionCodeMode_shouldIgnoreSkillHumanIdAndUseHumanDefault() {
        when(digitalHumanChannelService.resolveDefaultBotId(10L, 101L)).thenReturn(101L);
        when(botChannelService.getBotChannelCache(101L)).thenReturn(humanDefaultChannel);

        FunctionDetail skill = skill(50L, 0L, 20L);

        var result = support.resolveFunctionCode(new JSONObject(), curHuman, skill);

        Assertions.assertEquals(101L, result.botChannel().getBotId());
        Assertions.assertEquals(ChannelRouteReason.HUMAN_DEFAULT, result.routeReason());
    }

    @Test
    void createSkill_shouldUseOnlyTemplateChannelId() {
        when(botChannelService.getBotChannelCache(400L)).thenReturn(channel(400L));

        FunctionDetail template = skill(99L, 400L, 20L);

        var result = support.resolveCreateSkill(template);

        Assertions.assertEquals(400L, result.botChannel().getBotId());
        Assertions.assertEquals(ChannelRouteReason.SKILL_AT_SKILL_ID, result.routeReason());
    }

    @Test
    void functionCodeMode_shouldPreferClientChannelIdWhenSkillChannelMissing() {
        when(digitalHumanChannelService.isBound(10L, 205L)).thenReturn(true);
        when(botChannelService.getBotChannelCache(205L)).thenReturn(clientChannel);

        FunctionDetail skill = skill(50L, 0L, 0L);
        JSONObject msg = JSONObject.parseObject("{\"channelId\":205}");

        var result = support.resolveFunctionCode(msg, curHuman, skill);

        Assertions.assertEquals(205L, result.botChannel().getBotId());
        Assertions.assertEquals(ChannelRouteReason.MSG_CHANNEL_ID, result.routeReason());
    }

    @Test
    void standaloneChannelId_shouldFallbackWhenNotBound() {
        when(digitalHumanChannelService.isBound(10L, 999L)).thenReturn(false);
        when(digitalHumanChannelService.resolveDefaultBotId(10L, 101L)).thenReturn(101L);
        when(botChannelService.getBotChannelCache(101L)).thenReturn(humanDefaultChannel);

        JSONObject msg = JSONObject.parseObject("{\"channelId\":999}");

        var result = support.resolveStandaloneChannelId(msg, curHuman);

        Assertions.assertEquals(101L, result.botChannel().getBotId());
        Assertions.assertEquals(ChannelRouteReason.MSG_CHANNEL_ID_FALLBACK, result.routeReason());
    }

    @Test
    void resolveCurHuman_shouldSwitchWhenHumanCodePresent() {
        DigitalHuman atHuman = new DigitalHuman();
        atHuman.setId(20L);
        atHuman.setCode("dh002");
        when(digitalHumanService.getPortalDigitalHumanByCode("dh002")).thenReturn(atHuman);

        JSONObject msg = JSONObject.parseObject("{\"humanCode\":\"dh002\"}");

        DigitalHuman resolved = support.resolveCurHuman(msg, curHuman);

        Assertions.assertEquals(20L, resolved.getId());
    }

    @Test
    void detectMode_scheduleTaskWinsOverAiBrain() {
        WebhookVo vo = new WebhookVo();
        vo.setConversationType(ConversationType.TASK.getCode());

        Assertions.assertEquals(SkillChannelRouteSupport.Mode.SCHEDULE, SkillChannelRouteSupport.detectMode(vo, true));
    }

    private static BotChannel channel(long botId) {
        BotChannel ch = new BotChannel();
        ch.setBotId(botId);
        ch.setRoleType((byte) 0);
        return ch;
    }

    private static FunctionDetail skill(long id, long channelId, long humanId) {
        FunctionDetail skill = new FunctionDetail();
        skill.setId(id);
        skill.setChannelId(channelId);
        skill.setHumanId(humanId);
        return skill;
    }
}
