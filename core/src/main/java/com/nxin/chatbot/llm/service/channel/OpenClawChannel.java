package com.nxin.chatbot.llm.service.channel;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.llm.openclaw.service.OpenClawGatewayService;
import com.nxin.chatbot.llm.openclaw.service.OpenClawGatewayUserIdResolver;
import com.nxin.chatbot.llm.openclaw.service.OpenClawPendingQueueService;
import com.nxin.chatbot.llm.openclaw.service.OpenClawService;
import com.nxin.chatbot.llm.openclaw.service.UserOpenClawBindingService;
import com.nxin.chatbot.digital.service.DigitalHumanKnowledgeService;
import com.nxin.chatbot.knowledge.support.EnterpriseKbScopeFilter;
import com.nxin.chatbot.conversation.support.WebhookEnterpriseIdFillSupport;
import com.nxin.chatbot.llm.openclaw.service.OpenClawSkillDeployService;
import com.nxin.chatbot.llm.openclaw.support.OpenClawSkillDeployTriggerSupport;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawGatewayStatusResponse;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service("openClawChannel")
public class OpenClawChannel extends AbstractChannel implements LLMChannel {
    @Resource
    private OpenClawService openClawService;
    @Resource
    private OpenClawGatewayService openClawGatewayService;
    @Resource
    private UserOpenClawBindingService userOpenClawBindingService;
    @Resource
    private OpenClawGatewayUserIdResolver gatewayUserIdResolver;
    @Resource
    private OpenClawPendingQueueService openClawPendingQueueService;
    @Resource
    private OpenClawSkillDeployService openClawSkillDeployService;
    @Resource
    private DigitalHumanKnowledgeService digitalHumanKnowledgeService;
    /** 智农通 webhook 需异步触发生成，须走代理以生效 @Async */
    @Resource
    @Lazy
    private OpenClawChannel self;

    @Override
    public SysResult<?> webhook(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        List<ReplyData> res = new ArrayList<>(1);
        ReplyData replyData = new ReplyData();
        JSONObject customs = getCustoms(webhookVo);
        replyData.setCustoms(customs);
        replyData.setRecipient_id(webhookVo.getSender());
        replyData.setType(CallbackType.CAPTION.getCode());
        replyData.setMessageRound(webhookVo.getMessageRound());
        replyData.setQuestionId(webhookVo.getQuestionId());
        replyData.setText("");
        res.add(replyData);
        // 与 ChatChannel（webhookChatChannel）对齐：智农通等仅调 webhook 的入口也触发型对话
        self.webhookChatChannel(webhookVo, digitalHuman, botChannel);
        return SysResult.success(res);
    }

    @Async("asyncServiceExecutor")
    @Override
    public void webhookChatChannel(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        markChannelRequestStart(webhookVo, botChannel);
        mergeZskKnowledgeIntoWebhook(webhookVo, digitalHuman);
        Integer systemId = parseSystemId(webhookVo.getSystemId());
        Long userId = Long.parseLong(webhookVo.getBoId());
        String gatewayUserId = gatewayUserIdResolver.resolveGatewayUserId(String.valueOf(systemId), webhookVo.getBoId());
        if (!openClawGatewayService.isGatewayEnabled()) {
            log.info("[openclaw] 配置直连模式, questionId={}, userId={}", webhookVo.getQuestionId(), userId);
            openClawService.streamChat(this, webhookVo, digitalHuman, botChannel, botChannel.getHost(), botChannel.getAppKey(), gatewayUserId);
            return;
        }
        OpenClawGatewayStatusResponse status = openClawGatewayService.queryStatus(gatewayUserId);
        if (status == null) {
            log.warn("[openclaw] 网关查询失败，回退bot_channel配置: questionId={}, gatewayUserId={}", webhookVo.getQuestionId(), gatewayUserId);
            openClawService.streamChat(this, webhookVo, digitalHuman, botChannel, botChannel.getHost(), botChannel.getAppKey(), gatewayUserId);
            return;
        }
        if (!status.isReady()) {
            openClawPendingQueueService.enqueue(gatewayUserId, gatewayUserId, webhookVo, digitalHuman, botChannel);
            String pendingTip = "感谢您使用爱思Claw，您的专属服务构建中，请稍等!";
            runNextStepMessageByChannel(webhookVo, CallbackType.GENERATING, Scope.USER, "text", pendingTip, 0, SSEChannel.getChannel(webhookVo.getSseChannel()));
//            runNextStepWithZntBypass(
//                    webhookVo,
//                    CallbackType.GENERATING,
//                    Scope.USER,
//                    ContentType.TEXT.getCode(),
//                    pendingTip,
//                    0,
//                    SSEChannel.getChannel(webhookVo.getSseChannel()),
//                    digitalHuman
//            );
            return;
        }
        userOpenClawBindingService.saveOrUpdate(systemId, userId, status);
        // §5.1：仅 pot 已就绪时在 streamChat 前触发 CHAT_MESSAGE；humanId 用于 merge 绑人技能
        WebhookEnterpriseIdFillSupport.fillFromDigitalHuman(webhookVo, digitalHuman);
        OpenClawSkillDeployTriggerSupport.triggerChatMessage(
            openClawSkillDeployService, systemId, webhookVo, digitalHuman != null ? digitalHuman.getId() : null);
        openClawService.streamChat(this, webhookVo, digitalHuman, botChannel, status.getBaseUrl(), status.getApiKey(), gatewayUserId);
    }

    private Integer parseSystemId(String systemId) {
        try {
            return Integer.parseInt(systemId);
        } catch (RuntimeException e) {
            return 164;
        }
    }

    private void mergeZskKnowledgeIntoWebhook(WebhookVo webhookVo, DigitalHuman digitalHuman) {
        if (digitalHuman == null || digitalHuman.getId() == null) {
            return;
        }
        webhookVo.setMsgInput(digitalHumanKnowledgeService.mergeBoundZskIntoMsgInputString(
                digitalHuman, EnterpriseKbScopeFilter.parseEnterpriseId(webhookVo.getEnterpriseId()),
                webhookVo.getMsgInput()));
    }
}

