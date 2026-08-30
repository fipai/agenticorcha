package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

/**
 * 解析回调路由用的 OpenIM appId：优先 {@link ReplyData#getAppId()}，否则从 Redis/DB 还原 {@link WebhookVo}。
 */
@Component
public class ChatCallbackAppIdResolver {

    @Resource
    private RedisCache redisCache;
    @Resource
    private ChatMessageHistoryDao chatMessageHistoryDao;

    public Integer resolveAppId(ReplyData replyData) {
        if (replyData == null) {
            return null;
        }
        if (replyData.getAppId() != null) {
            return replyData.getAppId();
        }
        String messageRound = replyData.getMessageRound();
        String questionId = replyData.getQuestionId();
        if (StringUtils.isEmpty(messageRound) || StringUtils.isEmpty(questionId)) {
            return null;
        }
        String feedbackId = LLMCallback.concatFeedbackId(messageRound, questionId);
        WebhookVo webhookVo = redisCache.getCacheObject(RedisConstants.getWebhookVoByFeedbackIdKey(feedbackId));
        if (webhookVo == null) {
            ChatMessageHistory history = chatMessageHistoryDao.selectBYQuestionId(questionId);
            if (history == null || StringUtils.isEmpty(history.getParams())) {
                return null;
            }
            webhookVo = JSONObject.parseObject(history.getParams(), WebhookVo.class);
        }
        return webhookVo != null ? webhookVo.getAppId() : null;
    }
}
