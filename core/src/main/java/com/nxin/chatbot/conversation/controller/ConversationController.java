package com.nxin.chatbot.conversation.controller;

import com.nxin.chatbot.conversation.service.ConversationService;
import com.nxin.chatbot.llm.support.ReplyTimingEntryPoint;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


/**
 * 核心入口：聊天对话管理(智农通的消息链路走的就是这里)
 *
 * @author slj
 * @date 2023/06/26 14:16
 **/
@RestController
@RequestMapping("/api/con/v1/")
public class ConversationController {

    @Resource
    private ConversationService conversationService;

    /**
     * 1、核心对话接口
     * @param request request
     * @param webhookVo 对话参数
     * @return 对话信息
     */
    @RequestMapping("webhooks/rest/webhook")
    public SysResult<?> webhook(HttpServletRequest request, @RequestBody WebhookVo webhookVo) {
//        logger.info("【webhook】请求参数【{}】", webhookVo.toString());
        webhookVo.setReqUrl(request.getRequestURL().toString());
        webhookVo.setTimingEntryPoint(ReplyTimingEntryPoint.ZNT);
        return conversationService.webhookConversation(webhookVo);
    }

}
