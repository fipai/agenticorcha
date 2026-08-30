package com.nxin.chatbot.conversation.service.impl;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.enums.ConversationType;
import com.nxin.chatbot.conversation.service.ConversationBypassService;
import com.nxin.chatbot.conversation.support.WebhookTraceSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.llm.support.ReplyTimingIngressSupport;
import com.nxin.chatbot.sse.controller.SseEmitterServer;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Slf4j
@Service
public class ConversationBypassServiceImpl implements ConversationBypassService {


    @Resource
    private SseEmitterServer sseEmitterServer;
    @Resource
    private ReplyTimingIngressSupport replyTimingIngressSupport;
    @Resource
    private WebhookTraceSupport webhookTraceSupport;

    /**
     * 1 核心对话接口-旁路通道
     *
     * @param webhookVo webhookVo
     * @param userVo    userVo
     */
    @Override
    public SseEmitter bypassWebhook(WebhookVo webhookVo, UserVo userVo) {
        //        if (null == webhookVo.getMessages() || (StringUtils.isEmpty(webhookVo.getMessages().getPayload()) && StringUtils.isEmpty(webhookVo.getMessages().getTitle()))) {
//            return SysResult.fail("messages || (title 与 payload 同时为空) 不能为空");
//        }
        if (StringUtils.isEmpty(webhookVo.getBoId()) || StringUtils.isEmpty(webhookVo.getCode()) || null == webhookVo.getType()) {
            log.error("boId || code || type 不能为空");
            return null;
        }
        if (StringUtils.isEmpty(webhookVo.getQuestionId())) {
            return null;
        }
        // 定时任务立即执行：旁路仅承载 SSE，问答耗时由 schedule 入口统计，避免「Bypass / 未进通道」脏数据
        if (!isScheduleTaskBypass(webhookVo)) {
            replyTimingIngressSupport.markRequestIngress(webhookVo);
        }
        long time = System.currentTimeMillis();
        //1 参数处理 心联网-164
        //1.1 系统id
        String systemId = null != webhookVo.getSystemId() ? webhookVo.getSystemId() : "1";
        log.info("[旁路连接] 系统id：{}，时间：{}，问题id：{}", systemId, time, webhookVo.getQuestionId());
        if (null != webhookVo.getConversationId()) {
            webhookVo.setMessageRound(webhookVo.getConversationId());
        }
        if (null != webhookVo.getMessageRound() && null == webhookVo.getConversationId()) {
            webhookVo.setConversationId(webhookVo.getMessageRound());
        }
        webhookTraceSupport.applyWebhook(webhookVo);

        //1.4 处理sender-SSE连接id
        webhookVo.setSender(webhookVo.getQuestionId());
        //3、建立连接
        SseEmitter sseEmitter = sseEmitterServer.connect(webhookVo);

        return sseEmitter;
    }

    private static boolean isScheduleTaskBypass(WebhookVo webhookVo) {
        return webhookVo != null
                && webhookVo.getConversationType() != null
                && webhookVo.getConversationType() == ConversationType.TASK.getCode();
    }
}
