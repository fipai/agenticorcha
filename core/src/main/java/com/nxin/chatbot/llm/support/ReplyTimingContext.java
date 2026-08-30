package com.nxin.chatbot.llm.support;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import lombok.Getter;
import lombok.Setter;

/**
 * 单次问答耗时内存上下文（以 questionId 为 key）。
 */
@Getter
@Setter
public class ReplyTimingContext {

    private final String questionId;
    /** HTTP 请求 traceId 快照，供 FINISH 日志在 MDC 已清时使用 */
    private String traceId;
    private String conversationId;
    private Long userId;
    private String humanCode;
    private Integer systemId;
    private Integer roleType;
    private String entryPoint;
    private String messageChannel;
    private String channelName;
    private String channelSource;
    private String channelImpl;
    private Long resolvedBotId;
    private long controllerEntryMs;
    private long channelStartMs;
    private volatile boolean channelStarted;
    private volatile boolean firstResponseRecorded;
    private volatile long firstResponseMs;
    private volatile String firstEvent;
    private volatile boolean finished;
    private WebhookVo webhookVo;

    public ReplyTimingContext(String questionId) {
        this.questionId = questionId;
    }

    public void applyWebhookVo(WebhookVo webhookVo) {
        if (webhookVo == null) {
            return;
        }
        this.webhookVo = webhookVo;
        if (webhookVo.getConversationId() != null) {
            this.conversationId = webhookVo.getConversationId();
        }
        if (webhookVo.getBoId() != null) {
            try {
                this.userId = Long.parseLong(webhookVo.getBoId());
            } catch (NumberFormatException ignored) {
                // no-op
            }
        }
        if (webhookVo.getCode() != null) {
            this.humanCode = webhookVo.getCode();
        }
        if (webhookVo.getSystemId() != null) {
            try {
                this.systemId = Integer.parseInt(webhookVo.getSystemId());
            } catch (NumberFormatException ignored) {
                this.systemId = 1;
            }
        }
        if (webhookVo.getResolvedRoleType() != null) {
            this.roleType = webhookVo.getResolvedRoleType();
        }
        if (webhookVo.getTimingEntryPoint() != null) {
            this.entryPoint = webhookVo.getTimingEntryPoint();
        }
        if (webhookVo.getMessageChannel() != null) {
            this.messageChannel = webhookVo.getMessageChannel();
        }
        if (webhookVo.getResolvedBotId() != null) {
            this.resolvedBotId = webhookVo.getResolvedBotId();
        }
        if (StringUtils.isNotBlank(webhookVo.getResolvedChannelName())) {
            this.channelName = webhookVo.getResolvedChannelName().trim();
        }
        if (StringUtils.isNotBlank(webhookVo.getChannelSource())) {
            this.channelSource = webhookVo.getChannelSource().trim();
        }
    }
}
