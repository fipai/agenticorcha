package com.nxin.chatbot.llm.support;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.llm.enums.ChannelRouteReason;
import com.nxin.chatbot.llm.enums.RoleType;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ResolvedChannelSupportTest {

    @Test
    void apply_shouldStampBotIdAndChannelSource() {
        BotChannel botChannel = new BotChannel();
        botChannel.setBotId(205L);
        botChannel.setRoleType(Byte.parseByte(RoleType.OPENCLAW.getId()));
        botChannel.setName("OpenClaw 沙箱");

        WebhookVo webhookVo = new WebhookVo();
        ResolvedChannelSupport.apply(webhookVo, botChannel,
                ChannelRouteReason.SKILL_FUNCTION_CODE, skill(99L, "pig_price"));

        Assertions.assertEquals(205L, webhookVo.getResolvedBotId());
        Assertions.assertEquals("openclaw", webhookVo.getChannelSource());
        Assertions.assertEquals(Integer.parseInt(RoleType.OPENCLAW.getId()), webhookVo.getResolvedRoleType());
        Assertions.assertEquals("OpenClaw 沙箱", webhookVo.getResolvedChannelName());
        Assertions.assertEquals(ChannelRouteReason.SKILL_FUNCTION_CODE.getCode(), webhookVo.getChannelRouteReason());
        Assertions.assertEquals(99L, webhookVo.getResolvedSkillId());
        Assertions.assertEquals("pig_price", webhookVo.getResolvedFunctionCode());
    }

    @Test
    void effectiveChannelSource_shouldPreferWebhookValue() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setChannelSource("fast");
        Assertions.assertEquals("fast", ResolvedChannelSupport.effectiveChannelSource(webhookVo, "zxh2"));
    }

    @Test
    void resolveChannelSource_shouldMapZxh2AndFast() {
        Assertions.assertEquals("zxh2",
                ResolvedChannelSupport.resolveChannelSource(Byte.parseByte(RoleType.ZXH2.getId())));
        Assertions.assertEquals("fast",
                ResolvedChannelSupport.resolveChannelSource(Byte.parseByte(RoleType.FAST_CHANNEL.getId())));
    }

    private static FunctionDetail skill(Long id, String code) {
        FunctionDetail detail = new FunctionDetail();
        detail.setId(id);
        detail.setCode(code);
        return detail;
    }
}
