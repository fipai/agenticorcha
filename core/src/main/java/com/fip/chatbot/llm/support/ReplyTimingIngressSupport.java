package com.fip.chatbot.llm.support;

import com.fip.chatbot.bot.domain.BotChannel;
import com.fip.chatbot.rasa.vo.WebhookVo;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

@Component
public class ReplyTimingIngressSupport {

    @Resource
    private ChannelReplyTimingSupport channelReplyTimingSupport;

    public void markRequestIngress(WebhookVo webhookVo) {
        channelReplyTimingSupport.markRequestIngress(webhookVo);
    }

    public void markChannelStart(WebhookVo webhookVo, BotChannel botChannel, String channelImpl) {
        channelReplyTimingSupport.markChannelStart(webhookVo, botChannel, channelImpl);
    }

    public void recordAbort(WebhookVo webhookVo, String reason) {
        channelReplyTimingSupport.recordAbort(webhookVo, reason);
    }
}
