package com.nxin.chatbot.conversation.domain;

import lombok.Builder;
import lombok.Data;

/**
 * 会话标题异步生成任务参数。
 */
@Data
@Builder
public class TitleGenerateTask {

    private String conversationId;

    /** 入库时的临时标题（CAS 期望值） */
    private String provisionalTitle;

    /** 送入模型的种子内容 */
    private String seedContent;

    private Long userId;

    private Integer systemId;

    private String humanCode;

    /** 调用方已知应跳过 LLM（如敏感词命中） */
    private boolean skipLlm;
}
