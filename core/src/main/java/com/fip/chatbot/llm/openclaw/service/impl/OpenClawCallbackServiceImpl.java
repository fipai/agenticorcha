package com.nxin.chatbot.llm.openclaw.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.service.channel.OpenClawChannel;
import com.nxin.chatbot.llm.openclaw.service.OpenClawSkillDeployService;
import com.nxin.chatbot.llm.openclaw.support.OpenClawSkillDeployTriggerSupport;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.chatbot.llm.openclaw.service.OpenClawCallbackService;
import com.nxin.chatbot.llm.openclaw.service.OpenClawPendingQueueService;
import com.nxin.chatbot.llm.openclaw.service.OpenClawService;
import com.nxin.chatbot.llm.openclaw.service.UserOpenClawBindingService;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawGatewayStatusResponse;
import com.nxin.chatbot.llm.openclaw.vo.OpenClawPendingItem;
import jakarta.annotation.Resource;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class OpenClawCallbackServiceImpl implements OpenClawCallbackService {
    @Resource
    private OpenClawPendingQueueService pendingQueueService;
    @Resource
    private UserOpenClawBindingService bindingService;
    @Resource
    private OpenClawService openClawService;
    @Resource
    private OpenClawChannel openClawChannel;

    @Resource
    private OpenClawSkillDeployService openClawSkillDeployService;

    @Async("asyncServiceExecutor")
    @Override
    public void processCallback(JSONObject callback) {
        String userIdRaw = callback.getString("user_id");
        if (userIdRaw == null || userIdRaw.isBlank()) {
            log.warn("[openclaw] 回调缺少user_id, body={}", callback);
            return;
        }
        String[] parsed = parseUser(userIdRaw, callback.getString("system_id"));
        Integer systemId = Integer.parseInt(parsed[0]);
        Long userId = Long.parseLong(parsed[1]);
        OpenClawGatewayStatusResponse status = new OpenClawGatewayStatusResponse();
        status.setBaseUrl(getAny(callback, "base_url", "baseUrl"));
        status.setApiKey(getAny(callback, "api_key", "apiKey"));
        Integer k8sState = callback.getInteger("k8s_state");
        status.setK8sState(k8sState == null ? callback.getInteger("k8sState") : k8sState);
        status.setTaskId(getAny(callback, "task_id", "taskId"));
        status.setMessage(callback.getString("message"));
        log.info("[openclaw] 回调状态解析: userIdRaw={}, systemId={}, userId={}, k8sState={}, taskId={}",
                userIdRaw, systemId, userId, status.getK8sState(), status.getTaskId());
        bindingService.saveOrUpdate(systemId, userId, status);
        bindingService.setDomainRuntimeCache(userIdRaw, status.getK8sState());
        if (!status.isReady()) {
            log.info("[openclaw] 回调状态未就绪, userId={}, k8sState={}", userIdRaw, status.getK8sState());
            return;
        }
        log.info("[openclaw] 回调状态就绪，开始消费pending: userDomainKey={}, systemId={}, userId={}", userIdRaw, systemId, userId);
        AtomicBoolean skillDeployTriggered = new AtomicBoolean(false);
        pendingQueueService.consumeSequential(userIdRaw, item -> {
            if (skillDeployTriggered.compareAndSet(false, true)) {
                WebhookVo webhookVo = parseWebhookVo(item);
                if (webhookVo != null) {
                    OpenClawSkillDeployTriggerSupport.triggerPotFirstReady(
                        openClawSkillDeployService, systemId, webhookVo, parseHumanId(item));
                }
            }
            handleSinglePending(item, status, userIdRaw);
        });
    }

    private Long parseHumanId(OpenClawPendingItem item) {
        if (item == null || item.getDigitalHuman() == null || item.getDigitalHuman().isBlank()) {
            return null;
        }
        try {
            JSONObject json = JSONObject.parseObject(item.getDigitalHuman());
            return json == null ? null : json.getLong("id");
        } catch (RuntimeException e) {
            log.warn("[openclaw] 解析pending digitalHuman失败 questionId={}", item.getQuestionId());
            return null;
        }
    }

    private WebhookVo parseWebhookVo(OpenClawPendingItem item) {
        if (item == null || item.getWebhookVo() == null) {
            return null;
        }
        try {
            return JSONObject.parseObject(item.getWebhookVo(), WebhookVo.class);
        } catch (RuntimeException e) {
            log.warn("[openclaw] 解析pending webhookVo失败 questionId={}", item.getQuestionId());
            return null;
        }
    }

    private void handleSinglePending(OpenClawPendingItem item, OpenClawGatewayStatusResponse status, String gatewayUserId) {
        try {
            WebhookVo webhookVo = JSONObject.parseObject(item.getWebhookVo(), WebhookVo.class);
            if (webhookVo != null) {
                openClawChannel.runNextStepMessageByChannel(
                        webhookVo,
                        CallbackType.GENERATING,
                        Scope.USER,
                        "text",
                        "您的专属服务已就绪，正在为您处理请求。",
                        0,
                        SSEChannel.getChannel(webhookVo.getSseChannel())
                );
            }
            openClawService.streamFromPending(openClawChannel, item, status.getBaseUrl(), status.getApiKey(), gatewayUserId);
        } catch (RuntimeException e) {
            log.error("[openclaw] pending处理失败 questionId={}, msg={}", item.getQuestionId(), e.getMessage(), e);
        }
    }

    private String getAny(JSONObject data, String key1, String key2) {
        String value = data.getString(key1);
        return value == null ? data.getString(key2) : value;
    }

    private String[] parseUser(String userIdRaw, String systemIdRaw) {
        if (userIdRaw != null && userIdRaw.contains("#")) {
            String[] parts = userIdRaw.split("#", 2);
            return new String[]{parts[0], parts[1]};
        }
        String system = systemIdRaw;
        if (system == null || system.isBlank()) {
            Integer systemFromPending = pendingQueueService.resolveSystemIdFromPending(userIdRaw);
            if (systemFromPending != null) {
                system = String.valueOf(systemFromPending);
            }
        }
        if (system == null || system.isBlank()) {
            system = "164";
        }
        return new String[]{system, userIdRaw};
    }
}
