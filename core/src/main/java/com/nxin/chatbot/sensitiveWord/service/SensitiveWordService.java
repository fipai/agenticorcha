package com.nxin.chatbot.sensitiveWord.service;

import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sensitiveWord.domain.param.SensitiveWordStatisticParam;
import com.nxin.chatbot.sensitiveWord.vo.SensitiveWordStatisticVo;
import com.nxin.chatbot.sensitiveWord.vo.SensitiveWordTotalStatisticVo;

import java.util.List;

/**
 * 敏感词检查服务接口
 * 用于检查文本中是否包含敏感词
 *
 * @author system
 * @date 2025-01-XX
 */
public interface SensitiveWordService {

   /**
    * 检查文本中是否包含敏感词
    *
    * @param webhookVo 待检查的文本
    * @return true-包含敏感词，false-不包含敏感词
    */
    boolean containsSensitiveWord(WebhookVo webhookVo, String humanCode);


 /**
  * 检查文本中是否包含敏感词
  *
  * @param chatMessageConversation 待检查的文本
  * @return true-包含敏感词，false-不包含敏感词
  */
   boolean containsSensitiveWord(ChatMessageConversation chatMessageConversation, String humanCode);

    /**
     * 处理包含敏感词的文本
     * 如果包含敏感词，进行相应的处理（如替换、标记等）
     *
     * @param webhookVo
     * @return
     */
    void handleSensitiveWord(WebhookVo webhookVo);

    /**
     * 处理包含敏感词的对话
     * @param conversation
     */
    void handleSensitiveWord(ChatMessageConversation conversation);

    /**
     * 回复发布/落库前审核：按 moderation.config 的 severe/default 档位过滤文本；
     * 审核结果写入 sensitive_word_check_result，命中返回平台统一替换文案。
     */
    String filterAnswerBeforePublish(String rawAnswer, WebhookVo webhookVo, String humanCode);

    /**
     * 敏感词过滤统计（按日期分组，按一次问答去重）
     * 同 question_id 下问题/回复多行合并为 1 次，结果取 MAX(check_result)；question_id 为空按行计
     *
     * @param param 查询参数
     * @return 统计结果列表
     */
    List<SensitiveWordStatisticVo> getStatisticByDay(SensitiveWordStatisticParam param);

    /**
     * 敏感词过滤总数统计（按一次问答去重）
     * 统计去重后 check_result 三种状态总数：1-通过，2-疑似，3-拒绝；无筛选条件，返回全量
     *
     * @return 统计结果
     */
    SensitiveWordTotalStatisticVo getTotalStatistic();

    /**
     * 查询去重后的 req_url 列表
     * 用于在统计查询中作为过滤条件
     *
     * @return req_url 列表
     */
    List<String> getDistinctReqUrlList();
}
