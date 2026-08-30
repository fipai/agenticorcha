package com.nxin.chatbot.conversation.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.conversation.service.ConversationBypassService;
import com.nxin.chatbot.conversation.support.WebhookTraceSupport;
import com.nxin.chatbot.llm.support.ReplyTimingEntryPoint;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;


/**
 * 核心入口：聊天对话管理
 *
 * @author slj
 * @date 2023/06/26 14:16
 **/
@Slf4j
@RestController
@RequestMapping("/api/con/bypass/v1/")
public class ConversationBypassController extends BaseController {

    @Resource
    private ConversationBypassService conversationBypassService;

    @Resource
    private WebhookTraceSupport webhookTraceSupport;

    /**
     * 2、核心对话接口-chatBot 通道
     * @param request request
     * @param webhookVo 对话参数
     * @return 对话信息
     */
    @RequestMapping("webhooks/rest/webhook")
    public SseEmitter bypassWebhook(HttpServletRequest request, @RequestBody WebhookVo webhookVo) {
        UserVo userVo = getCasLoginUser();
        if (userVo != null && webhookVo.getBoId() == null) {
            webhookVo.setBoId(userVo.getBoId());
        }
        webhookVo.setTimingEntryPoint(ReplyTimingEntryPoint.BYPASS);
        webhookTraceSupport.applyWebhook(webhookVo);
        webhookTraceSupport.setEntryPoint(ReplyTimingEntryPoint.BYPASS);
        log.info("[webhook-entry] uri={} async={} code={} boId={} questionId={} conversationId={}",
                request.getRequestURI(), webhookVo.getAsync(), webhookVo.getCode(), webhookVo.getBoId(),
                webhookVo.getQuestionId(), webhookVo.getConversationId());
        return conversationBypassService.bypassWebhook(webhookVo, userVo);
    }


}
