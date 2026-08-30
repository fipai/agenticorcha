package com.nxin.chatbot.sse.entity;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 *{"event":"start","time":1729495776,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae"}
 * {"event":"caption","time":1729495675,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae","human_code":"as-sdi88zk4rf","type":"text","content":"生成中","positoin":6,"createTime":1729495671"}
 * {"event":"generating","time":1729495675,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae","human_code":"as-sdi88zk4rf","type":"text","content":"","positoin":6,"createTime":1729495671"}
 * {"event": "reply", "question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae,"human_code":"as-sdi88zk4rf","type":"text","content":"","positoin":6,"createTime":1729495671"}
 * {"event":"end","time":1729495675,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae"}
 * {"event":"finish","time":1729495675,"question_id":"d39ee993638276fafab069dc5022aaea988f41b1","conversation_id":"6e4f7e73-2c68-48d9-90d5-95424757a5ae"}
 */
@Data
public class ChatChannelEvent implements Serializable {
    @Serial
    private static final long serialVersionUID = -4420711706206788311L;
    private String event;
    private String boId;
    private Long time = System.currentTimeMillis();
    private String questionId;
    private String conversationId;
    private String humanCode;
    private String type;
    private String content;
    private Integer position;
    private Long createTime;
    private String id;
    private String classId;
    /**
     * 相关链接
     */
    private JSONArray table_links;
    /**
     * 数据域
     */
    private JSONArray domain;

    private JSONArray constraint;
    private JSONArray searchResult;
    /**
     * 异步任务参数
     * "asyncTask"[{"title":"异步任务1","code":"1e7e32624da84f2c9b45fdd1f7200fc9","process":"1","createTime":"1766128735897","endTime":"1766128735897","reply":[{"content":"异步回复1内容","contentType":"text","time":"1766128735897"}]}]
     */
    private JSONArray asyncTask;
    /**
     * 异步任务数量（用于async-start事件）
     */
    private Integer asyncCount;

    private List<String> caption;
    private JSONArray tools;
    /**
     * 快速通道：智能注入命中（event=injected，type=injected）
     */
    private JSONObject injected;
    /**
     * 快速通道：单条引用（event=citation，type=citation；多条时分多次 SSE）
     */
    private JSONObject citation;
    /**
     * 快速通道：追问建议（event=followups，type=followups）
     */
    private JSONArray followups;
    /**
     * 快速通道：可信度（event=trust，type=trust）
     */
    private JSONObject trust;
    /**
     * 快速通道：数据集澄清（event=options，type=options）
     */
    private JSONObject options;
    /**
     * 快速通道：AI Brain 会话 ID（仅历史入库，一般不单独 SSE）
     */
    private String brainConversationId;
     /**
     * 是否包含敏感词
     */
    private Boolean containsSensitiveWord = false;

    public static ChatChannelEvent getStartEvent(String event, String questionId, String conversationId) {
        ChatChannelEvent startEvent = new ChatChannelEvent();
        startEvent.setEvent(event);
        if (StringUtils.isNotEmpty(questionId)) {
            startEvent.setQuestionId(questionId);
        }
        if (StringUtils.isNotEmpty(conversationId)) {
            startEvent.setConversationId(conversationId);
        }
        return startEvent;
    }

    public ChatChannelEvent() {
    }

    public ChatChannelEvent(String event, Long time, String questionId, String conversationId,
                            String humanCode, String type, String content, Integer position, Long createTime, Boolean containsSensitiveWord) {
        this.event = event;
        this.time = time;
        this.questionId = questionId;
        this.conversationId = conversationId;
        this.humanCode = humanCode;
        this.type = type;
        this.content = content;
        this.position = position;
        this.createTime = createTime;
        this.containsSensitiveWord = containsSensitiveWord;
    }

    public ChatChannelEvent(String event, Long time, String questionId, String conversationId,
                            String humanCode, String type, String content, Integer position, Long createTime,
                            JSONArray table_links, JSONArray domain, JSONArray constraint) {
        this.event = event;
        this.time = time;
        this.questionId = questionId;
        this.conversationId = conversationId;
        this.humanCode = humanCode;
        this.type = type;
        this.content = content;
        this.position = position;
        this.createTime = createTime;
        this.table_links = table_links;
        this.domain = domain;
        this.constraint = constraint;
    }
}
