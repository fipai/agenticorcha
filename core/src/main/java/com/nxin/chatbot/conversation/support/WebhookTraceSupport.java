package com.nxin.chatbot.conversation.support;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.common.utils.uuid.UUID;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Webhook 分布式排障：HTTP 线程 MDC（traceId / questionId / conversationId / boId）与异步传播。
 */
@Component
public class WebhookTraceSupport {

    public static final String HEADER_TRACE_ID = "X-Trace-Id";
    public static final String HEADER_REQUEST_ID = "X-Request-Id";

    public static final String MDC_TRACE_ID = "traceId";
    public static final String MDC_QUESTION_ID = "questionId";
    public static final String MDC_CONVERSATION_ID = "conversationId";
    public static final String MDC_BO_ID = "boId";
    public static final String MDC_ENTRY_POINT = "entryPoint";
    public static final String MDC_POD = "pod";

    private final String podName;

    @Value("${chatbot.trace.mdc.enabled:true}")
    private boolean enabled;

    public WebhookTraceSupport() {
        this.podName = resolvePodName();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getPodName() {
        return podName;
    }

    /**
     * Filter 入口：写入 traceId、pod。
     */
    public void beginHttpRequest(HttpServletRequest request) {
        if (!enabled) {
            return;
        }
        MDC.put(MDC_TRACE_ID, resolveTraceId(request));
        MDC.put(MDC_POD, podName);
    }

    /**
     * questionId / conversationId / boId 确定后刷新 MDC（幂等）。
     */
    public void applyWebhook(WebhookVo webhookVo) {
        if (!enabled || webhookVo == null) {
            return;
        }
        if (isValidQuestionId(webhookVo.getQuestionId())) {
            MDC.put(MDC_QUESTION_ID, webhookVo.getQuestionId().trim());
        }
        if (StringUtils.isNotBlank(webhookVo.getConversationId())) {
            MDC.put(MDC_CONVERSATION_ID, webhookVo.getConversationId().trim());
        }
        if (StringUtils.isNotBlank(webhookVo.getBoId())) {
            MDC.put(MDC_BO_ID, webhookVo.getBoId().trim());
        }
        if (StringUtils.isNotBlank(webhookVo.getTimingEntryPoint())) {
            MDC.put(MDC_ENTRY_POINT, webhookVo.getTimingEntryPoint().trim());
        }
    }

    public void setEntryPoint(String entryPoint) {
        if (!enabled || StringUtils.isBlank(entryPoint)) {
            return;
        }
        MDC.put(MDC_ENTRY_POINT, entryPoint.trim());
    }

    public String currentTraceId() {
        return MDC.get(MDC_TRACE_ID);
    }

    public void clear() {
        MDC.clear();
    }

    /**
     * 异步线程池 TaskDecorator：提交时复制当前 MDC。
     */
    public Runnable decorate(Runnable runnable) {
        if (!enabled) {
            return runnable;
        }
        Map<String, String> context = MDC.getCopyOfContextMap();
        return () -> {
            Map<String, String> previous = MDC.getCopyOfContextMap();
            try {
                if (context == null) {
                    MDC.clear();
                } else {
                    MDC.setContextMap(context);
                }
                runnable.run();
            } finally {
                if (previous == null) {
                    MDC.clear();
                } else {
                    MDC.setContextMap(previous);
                }
            }
        };
    }

    public static String resolveTraceId(HttpServletRequest request) {
        if (request != null) {
            String fromHeader = firstNonBlank(
                    request.getHeader(HEADER_TRACE_ID),
                    request.getHeader(HEADER_REQUEST_ID));
            if (StringUtils.isNotBlank(fromHeader)) {
                return normalizeTraceId(fromHeader);
            }
        }
        return newTraceId();
    }

    public static String newTraceId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    public static String normalizeTraceId(String raw) {
        if (StringUtils.isBlank(raw)) {
            return newTraceId();
        }
        String trimmed = raw.trim();
        return trimmed.length() > 128 ? trimmed.substring(0, 128) : trimmed;
    }

    public static boolean isValidQuestionId(String questionId) {
        return StringUtils.isNotBlank(questionId) && !"-1".equals(questionId.trim());
    }

    private static String resolvePodName() {
        String host = firstNonBlank(System.getenv("HOSTNAME"), System.getenv("COMPUTERNAME"));
        if (StringUtils.isNotBlank(host)) {
            return host.trim();
        }
        return "unknown";
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (StringUtils.isNotBlank(value)) {
                return value.trim();
            }
        }
        return null;
    }
}
