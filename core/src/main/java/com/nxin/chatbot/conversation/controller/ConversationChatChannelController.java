package com.nxin.chatbot.conversation.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.utils.IpUtils;
import com.nxin.chatbot.conversation.service.ConversationChatChannelService;
import com.nxin.chatbot.conversation.support.WebhookEnterpriseIdFillSupport;
import com.nxin.chatbot.conversation.support.WebhookTraceSupport;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.rasa.support.WebhookMsgInputSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.llm.support.ReplyTimingEntryPoint;
import com.nxin.chatbot.llm.support.ReplyTimingIngressSupport;
import com.nxin.chatbot.sse.controller.SseEmitterAsyncServer;
import com.nxin.chatbot.toolproxy.config.ToolGatewayProperties;
import com.nxin.chatbot.toolauth.domain.ToolAuthSession;
import com.nxin.chatbot.toolauth.service.ToolAuthTokenService;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;


/**
 * 核心入口：聊天对话管理
 * 同时承载 CAS（/api/con/chat/v1/）与 商城（/api/ex/chat/v1/）两条认证链路，
 * 用户统一通过 getLoginUser(request) 获取，/api/ex/ 路径要求用户非空。
 *
 * @author slj
 * @date 2023/06/26 14:16
 **/
@Slf4j
@RestController
@RequestMapping({"/api/con/chat/v1/", "/api/ex/chat/v1/"})
public class ConversationChatChannelController extends BaseController {

    @Resource
    private ConversationChatChannelService conversationChatChannelService;

    @Resource
    private SseEmitterAsyncServer sseEmitterAsyncServer;

    @Resource
    private WebhookTraceSupport webhookTraceSupport;

    @Resource
    private ReplyTimingIngressSupport replyTimingIngressSupport;

    @Resource
    private ToolAuthTokenService toolAuthTokenService;

    @Resource
    private ToolGatewayProperties toolGatewayProperties;

    @Resource
    private DigitalHumanDao digitalHumanDao;

    /**
     * 核心对话接口-chatBot 通道
     * @param request   HTTP 请求
     * @param response  HTTP 响应（SSE 防缓冲头）
     * @param webhookVo 对话参数
     * @return SSE 对话信息流
     */
    @RequestMapping("webhooks/rest/webhook")
    public SseEmitter chatChannelWebhook(HttpServletRequest request, HttpServletResponse response, @RequestBody WebhookVo webhookVo) {
        applySseHeaders(response);
        WebhookMsgInputSupport.deduplicateSkillIds(webhookVo);
        String uri = request.getRequestURI();
        if (uri.startsWith("/api/ex/")) {
            WebhookMsgInputSupport.mergeExRequestParams(webhookVo, request);
        }
        UserVo userVo = getLoginUser(request);
        if (uri.startsWith("/api/ex/") && userVo == null) {
            log.warn("[webhook] ex路径未获取到登录用户，拒绝请求");
            return null;
        }
        webhookVo.setIpAddress(IpUtils.getIpAddr(request));
        webhookVo.setReqUrl(request.getRequestURL().toString());
        if (userVo != null) {
            webhookVo.setBoId(userVo.getBoId());
        }
        fillEnterpriseIdFromDigitalHuman(webhookVo);
        // 签发 toolToken 写入 requestParams.header.X-Tool-Token；失败不阻断对话
        if (userVo != null && toolGatewayProperties.isEnabled()) {
            try {
                ToolAuthSession session = buildSessionFromWebhook(webhookVo, userVo);
                String toolToken = toolAuthTokenService.createToken(String.valueOf(userVo.getBoId()), session);
                WebhookMsgInputSupport.injectToolToken(webhookVo, toolToken);
                log.info("[webhook] toolToken issued sid={} boId={}", session.getSid(), userVo.getBoId());
            } catch (RuntimeException e) {
                log.warn("[webhook] toolToken issue failed boId={}", userVo.getBoId(), e);
            }
        }
        webhookTraceSupport.applyWebhook(webhookVo);
        log.info("[webhook-entry] uri={} async={} code={} boId={} questionId={} conversationId={}",
                uri, webhookVo.getAsync(), webhookVo.getCode(), webhookVo.getBoId(),
                webhookVo.getQuestionId(), webhookVo.getConversationId());
        if (webhookVo.getAsync() == 1) {
            log.info("[webhook] 创建异步通道");
            webhookVo.setTimingEntryPoint(ReplyTimingEntryPoint.CHAT_BOT_ASYNC);
            webhookTraceSupport.setEntryPoint(ReplyTimingEntryPoint.CHAT_BOT_ASYNC);
            replyTimingIngressSupport.markRequestIngress(webhookVo);
            return sseEmitterAsyncServer.connect(webhookVo);
        }
        webhookVo.setTimingEntryPoint(ReplyTimingEntryPoint.CHAT_BOT);
        webhookTraceSupport.setEntryPoint(ReplyTimingEntryPoint.CHAT_BOT);
        return conversationChatChannelService.chatChannelWebhookConversation(webhookVo, userVo);
    }

    private ToolAuthSession buildSessionFromWebhook(WebhookVo webhookVo, UserVo userVo) {
        ToolAuthSession session = new ToolAuthSession();
        session.setUserId(String.valueOf(userVo.getBoId()));
        session.setEnterpriseId(webhookVo.getEnterpriseId());
        session.setGroupId(webhookVo.getGroupId());
        session.setSystems(webhookVo.getSystems());
        session.setFactoryId(webhookVo.getFactoryId());
        session.setFactoryKey(webhookVo.getFactoryKey());
        session.setConversationId(webhookVo.getConversationId());
        session.setActor("chat");
        if (webhookVo.getType() != null && webhookVo.getType() == 3) {
            session.setHumanCode(webhookVo.getCode());
        } else {
            session.setAccountId(webhookVo.getCode());
        }
        return session;
    }

    private void fillEnterpriseIdFromDigitalHuman(WebhookVo webhookVo) {
        if (webhookVo == null || StringUtils.isNotBlank(webhookVo.getEnterpriseId())) {
            return;
        }
        if (webhookVo.getType() == null || webhookVo.getType() != 3 || StringUtils.isBlank(webhookVo.getCode())) {
            return;
        }
        DigitalHuman human = digitalHumanDao.selectByCode(webhookVo.getCode().trim());
        WebhookEnterpriseIdFillSupport.fillFromDigitalHuman(webhookVo, human);
    }

    private void applySseHeaders(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("Connection", "keep-alive");
        response.setHeader("X-Accel-Buffering", "no");
    }
}
