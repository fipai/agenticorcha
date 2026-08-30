package com.nxin.chatbot.schedule.support;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.support.ReplyTimingEntryPoint;
import com.nxin.chatbot.llm.support.ReplyTimingIngressSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.chatbot.sse.service.SsePushService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 立即执行失败时向已建立的 bypass SSE 推送错误回复并结束流，避免前端一直 loading。
 */
@Slf4j
@Component
public class ScheduleTaskSseNotifier {

    @Resource
    private SsePushService ssePushService;
    @Resource
    private ReplyTimingIngressSupport replyTimingIngressSupport;

    public void pushImmediateFailure(String traceId, String conversationId, String humanCode, String message) {
        if (StringUtils.isBlank(traceId)) {
            return;
        }
        String text = StringUtils.isBlank(message) ? ScheduleTaskFailureMessages.DEFAULT_HINT : message.trim();
        abortOrphanReplyTiming(traceId, conversationId, humanCode, "schedule-immediate-fail");
        long now = System.currentTimeMillis();
        try {
            ChatChannelEvent reply = new ChatChannelEvent(
                    CallbackType.REPLY.getCode(),
                    now,
                    traceId,
                    conversationId,
                    humanCode,
                    "text",
                    text,
                    0,
                    now,
                    false);
            ssePushService.push(SSEChannel.CHAT_BOT, traceId, reply);
            ChatChannelEvent finish = ChatChannelEvent.getStartEvent(
                    CallbackType.FINISH.getCode(), traceId, conversationId);
            ssePushService.push(SSEChannel.CHAT_BOT, traceId, finish);
            log.info("[schedule-sse] pushed failure traceId={} conversationId={}", traceId, conversationId);
        } catch (RuntimeException ex) {
            log.warn("[schedule-sse] push failure skipped traceId={} : {}", traceId, ex.getMessage());
        }
    }

    /**
     * 关闭 bypass 遗留或 schedule 执行前失败的耗时上下文，避免 30 分钟超时落库。
     */
    void abortOrphanReplyTiming(String traceId, String conversationId, String humanCode, String reason) {
        WebhookVo vo = new WebhookVo();
        vo.setQuestionId(traceId);
        vo.setConversationId(conversationId);
        vo.setCode(humanCode);
        vo.setTimingEntryPoint(ReplyTimingEntryPoint.SCHEDULE);
        replyTimingIngressSupport.recordAbort(vo, reason);
    }
}
