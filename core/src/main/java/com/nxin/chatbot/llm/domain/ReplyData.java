package com.nxin.chatbot.llm.domain;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.common.utils.uuid.IdUtils;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import lombok.Data;

import java.util.List;

/**
 * 回复对象
 *
 * @author slj
 * @date 2023/08/25 10:39
 **/
@Data
public class ReplyData {
    private String recipient_id;
    /**
     * callbackV2：智农通用户 boId
     */
    private Long userId;
    /**
     * callbackV2：公众号 accountId
     */
    private String accountId;
    /**
     * callbackV2：公众号 jid
     */
    private String accountJid;
    private String text;
    /**
     * 文本类型：html markdown pdf image
     */
    private String textType = ContentType.MARKDOWN.getCode();
    /**
     * 事件类型： caption replay finish
     */
    private String type;
    private String messageRound;
    /**
     *  custom 自定义参数
     *  asyncTask:[{“title”:“异步任务1”,code:"1e7e32624da84f2c9b45fdd1f7200fc9（唯一串）","process":"1","createTime":"1766128735897","endTime":"1766128735897","reply":[{"content":"异步回复1内容","contentType":"text","time":"1766128735897"},{"content":"异步回复2内容","contentType":"text","time":"1766128735899"}]}]
     *  id: 回复id
     */
    private JSONObject customs;
    /**
     * 问话id
     */
    private String questionId;
    /**
     * OpenIM 应用 id，非 null 时回调走 im-hook
     */
    private Integer appId;

    private List<Buttons> buttons;
    /**
     * 相关链接
     */
    private JSONArray table_links;
    /**
     * 数据域
     */
    private JSONArray domain;

    private JSONArray constraint;



    public ReplyData() {
    }

    public ReplyData(String text, String type, String messageRound, String questionId) {
        this.text = text;
        this.type = type;
        this.messageRound = messageRound;
        this.questionId = questionId;
    }
    public ReplyData(String text, String type, String messageRound, String questionId, JSONObject customs) {
        this.text = text;
        this.type = type;
        this.messageRound = messageRound;
        this.questionId = questionId;
        this.customs = customs;
    }
    public ReplyData(String text, String textType, String type, String messageRound, String questionId, JSONObject customs) {
        this.text = text;
        this.textType = textType;
        this.type = type;
        this.messageRound = messageRound;
        this.questionId = questionId;
        this.customs = customs;
    }
    public ReplyData(String recipientId, String text, String type, String messageRound, String questionId) {
        this.recipient_id = recipientId;
        this.text = text;
        this.type = type;
        this.messageRound = messageRound;
        this.questionId = questionId;
    }


    public ReplyData(String text, String type, String messageRound, String questionId, JSONArray table_links, JSONArray domain) {
        this.text = text;
        this.type = type;
        this.messageRound = messageRound;
        this.questionId = questionId;
        this.table_links = table_links;
        this.domain = domain;
    }

    public ReplyData(LLMCallback llmCallback, WebhookVo webhookVo) {
        this.text = llmCallback.getContent();
        this.type = llmCallback.getType();
        this.messageRound = webhookVo.getMessageRound();
        this.questionId = webhookVo.getQuestionId();
        this.appId = webhookVo.getAppId();
        this.table_links = llmCallback.getTable_links();
        this.domain = llmCallback.getApi_domain();
        this.customs = webhookVo.getCustoms();
        if (!StringUtils.isEmpty(llmCallback.getContent_type())) {
            this.textType = llmCallback.getContent_type();
        }
        if (null != llmCallback.getConstraint()) {
            this.constraint = llmCallback.getConstraint();
        }
        if (null != llmCallback.getAsyncTask()) {
            this.customs.put("asyncTask", llmCallback.getAsyncTask());
        }
        if (null != llmCallback.getAsyncCount()) {
            this.customs.put("asyncCount", llmCallback.getAsyncCount());
        }
        this.customs.put("replyId",null != llmCallback.getId()? llmCallback.getId() : IdUtils.fastSimpleUUID());
        llmCallback.setId(llmCallback.getId());
    }

    public static ReplyData handleReplyData(WebhookVo webhookVo, String text, String backType, ContentType contentType, JSONObject customs) {
        ReplyData replyData = new ReplyData(webhookVo.getSender(), text, backType, webhookVo.getMessageRound(), webhookVo.getQuestionId());
        replyData.setAppId(webhookVo.getAppId());
        replyData.setCustoms(customs);
        // 模板回复 使用html 渲染
        replyData.setTextType(contentType.getCode());
        return replyData;
    }

    /**
     * 生成回复 2024-06-19
     * @param webhookVo webhookVo
     * @param text      text
     * @param backType  backType
     * @return ReplyData
     */
    public static ReplyData handleReplyData(WebhookVo webhookVo, String text, String backType) {
        ReplyData replyData = new ReplyData(webhookVo.getSender(), text, backType, webhookVo.getMessageRound(), webhookVo.getQuestionId());
        replyData.setAppId(webhookVo.getAppId());
        // 模板回复 使用MARKDOWN 渲染
        if (CallbackType.REPLY.getCode().equals(backType)) {
            replyData.setTextType(ContentType.MARKDOWN.getCode());
        }
        return replyData;
    }
}
