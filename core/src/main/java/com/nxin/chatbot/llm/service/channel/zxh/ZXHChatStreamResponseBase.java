package com.nxin.chatbot.llm.service.channel.zxh;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.llm.enums.ContentType;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;
import java.util.HashMap;
import java.util.List;

/**
 * {"type": "start", "time": 1738825218.377727, "feedback_id": "message-round:$1166503851785146:$735,2171568613219841:$1734419391953#5b9a0e921e7b44449aabe95b837ffb1c", "question_id": "1", "conversation_id": "bca6376c-7f3a-4c76-a262-afc00e21f01e"}
 * {"type": "generating", "feedback_id": "message-round:$1166503851785146:$735,2171568613219841:$1734419391953#5b9a0e921e7b44449aabe95b837ffb1c", "conversation_id": "bca6376c-7f3a-4c76-a262-afc00e21f01e", "content": "很高兴", "content_type": "text"}
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class ZXHChatStreamResponseBase implements Serializable {

    @Serial
    private static final long serialVersionUID = 8529526455074300661L;
    private String id;
    private String type;
    /** 与 type 等价，部分上游使用 event 字段 */
    private String event;
    /** token_usage 旧版：payload JSON 字符串；新版可为空，明细在 request */
    private String payload;
    /** token_usage 当次问答 token 明细（仅 request 入库，忽略 session） */
    private JSONObject request;
    /** token_usage 会话累计（不入库） */
    private JSONObject session;
    /** token_usage 模型名 */
    private String model;
    /** token_usage 上游 thread_id */
    private String thread_id;
    private String time = String.valueOf(System.currentTimeMillis());
    private String feedback_id;
    private String question_id;
    private String conversation_id;
    private String content;
    private String classId;
    /**
     *     text
     *     html
     *     markdown
     *     video
     *     img
     *     pdf
     */
    private String content_type = "text";
    private String humanCode;
    private JSONArray search_result;
    private HashMap<String,Long> token_total;
    private JSONArray asyncTask;
    private List<String> caption;
    private JSONArray tool_call;
    private JSONArray tool_result;

    public ContentType getContentType () {
        return ContentType.getInstance(this.content_type);
    }

}
