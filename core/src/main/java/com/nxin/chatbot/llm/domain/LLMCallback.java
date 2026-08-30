package com.nxin.chatbot.llm.domain;

import com.alibaba.fastjson2.JSONArray;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import lombok.Data;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * 大模型回调对象
 *
 * @author slj
 * @date 2023/09/06 15:46
 **/
@Data
@ToString
public class LLMCallback implements Serializable {

    /**
     * 是否开启模板回复---- dev 开启  pro 不开启
     */
    public static final String MODEL_REPLY = ConfigService.getAppConfig().getProperty("modelreply", "dev");
    @Serial
    private static final long serialVersionUID = -1537841771514825140L;
    /**
     * {
     * “feedback_id”:"111",
     * "type":"finish",
     * "content":"finish"
     * }
     */
    private String feedback_id;
    private String type;
    private String content;
    private String content_type;
    private String conversation_id;
    private JSONArray chat_history;
    /**
     * 相关链接
     */
    private JSONArray table_links;
    /**
     * 数据域/数据来源
     */
    private JSONArray api_domain;
    private String usage_percentage;
    private JSONArray constraint;
    private String humanCode;
    private JSONArray search_result;
    private WebhookVo webhookVo;
    /**
     * 异步任务参数
     *
     * 记录
     * "asyncTask"[{“title”:“异步任务1”,code:"1e7e32624da84f2c9b45fdd1f7200fc9（唯一串）","process":"1","createTime":"1766128735897","endTime":"1766128735897",
     *   "reply":[{"content":"异步任务1-回复1内容","contentType":"text","time":"1766128735897"}]}]
     *
     * "asyncTask"[{“title”:“异步任务1”,code:"1e7e32624da84f2c9b45fdd1f7200fc9（唯一串）","process":"2","createTime":"1766128735897","endTime":"1766128735899",
     * "reply":[{"content":"异步任务1-回复2内容","contentType":"text","time":"1766128735899"}]}]
     */
    private JSONArray asyncTask;
    private Integer asyncCount;
    /**
     * 回复ID
     */
    private String id;

    /**
     * feedback_id 组合和逻辑变更为   轮次id # 模板问题
     * index =0 -->轮次id
     * index =1 -->问话id
     *
     * @param feedbackId feedback_id
     * @param index      下标
     * @return 字符串
     */
    public static String handleFeedbackId(String feedbackId, int index) {
        String[] split = feedbackId.split("#");
        return split[index];
    }

    public static String[] handleSplitFeedbackId(String feedbackId) {
        return feedbackId.split("#");
    }

    /**
     * 拼接feedbackId
     *
     * @param roundId    轮次id
     * @param questionId 问话id
     * @return feedbackId
     */
    public static String concatFeedbackId(String roundId, String questionId) {
        return String.format("%s#%s", roundId, questionId);
    }

    /**
     * 获取轮次id
     *
     * @param feedbackId 回调id
     * @return 轮次id
     */
    public static String getRoundId(String feedbackId) {
        return handleFeedbackId(feedbackId, 0);
    }

    /**
     * 获取问话id
     *
     * @param feedbackId 回调id
     * @return  问话id
     */
    public static String getQuestionId(String feedbackId) {
        return handleFeedbackId(feedbackId, 1);
    }
}
