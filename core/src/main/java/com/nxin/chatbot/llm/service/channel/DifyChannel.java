package com.nxin.chatbot.llm.service.channel;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.dify.service.DifyService;
import com.nxin.chatbot.dify.vo.MessageDify;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import com.nxin.chatbot.llm.domain.*;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ResponseMode;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

import static com.nxin.common.constants.Constants.DEFAULT_PIG_FARM_ID;
import static com.nxin.common.constants.Constants.SPRING_PROFILES_ACTIVE;

/**
 * dify-通道
 *
 * @author slj
 * @date 2024/05/09 10:47
 **/
@Service
@Slf4j
public class DifyChannel extends AbstractChannel implements LLMChannel {

    @Resource
    private DifyService difyService;
    @Resource
    private RedisCache redisCache;

    /**
     * 核心：会话接口
     *
     * @param webhookVo 参数
     * @return 聊天返回
     */
    @Override
    public SysResult<?> webhook(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        //1、组合参数
        MessageDify messageDify = handleParams(webhookVo);
        //2、发送请求
        log.info("模型参数：{}", JSON.toJSONString(messageDify));
        difyService.asyncChatMessage(webhookVo, messageDify, botChannel, digitalHuman);
        //3、组合结果
        List<ReplyData> res = handleResult("", webhookVo);
        return SysResult.success(res);
    }

    /**
     * 处理返回结果
     *
     * @param result    回复
     * @param webhookVo 参数
     * @return 结果
     */
    public List<ReplyData> handleResult(String result, WebhookVo webhookVo) {
        List<ReplyData> res = new ArrayList<>(1);
        ReplyData replyData = new ReplyData();
        JSONObject customs = getCustoms(webhookVo);
        replyData.setCustoms(customs);
        replyData.setRecipient_id(webhookVo.getSender());
        replyData.setType(CallbackType.CAPTION.getCode());
        replyData.setMessageRound(webhookVo.getMessageRound());
        replyData.setQuestionId(webhookVo.getQuestionId());
        replyData.setText("模型开始生成中....");
        res.add(replyData);
        return res;
    }

    private MessageDify handleParams(WebhookVo webhookVo) {
        MessageDify messageDify = new MessageDify();
        //1、inputs
        messageDify.getInputs().put("userId", webhookVo.getBoId());
        messageDify.getInputs().put("enterpriseId", webhookVo.getEnterpriseId());
        messageDify.getInputs().put("groupId", webhookVo.getGroupId());
        if (StringUtils.isNotEmpty(webhookVo.getFactoryId()) && StringUtils.isNotEmpty(webhookVo.getFactoryKey())) {
            String factoryKey = webhookVo.getFactoryKey();
            if (!SPRING_PROFILES_ACTIVE.equals("pro") && "pigFarmId".equals(factoryKey)) {
                messageDify.getInputs().put(factoryKey, DEFAULT_PIG_FARM_ID);
            } else {
                messageDify.getInputs().put(factoryKey, webhookVo.getFactoryId());
            }
        } else {
            messageDify.getInputs().put("pigFarmId", "2103231752110001077");
        }
        //2 query
        messageDify.setQuery(webhookVo.getMessages().getTitle());
        //3 response_mode
        messageDify.setResponse_mode(ResponseMode.STREAMING.getCode());
        //4 conversation_id回话id 控制规则：本轮次近10分钟有交流继承最近一个轮次id
        String key = getKey(webhookVo);
        String conversationId = redisCache.getCacheObject(key);
        if (null == conversationId) {
            conversationId = "";
        }
        log.info("channel:coversation_id:{}<---->key:{},", conversationId, key);
        messageDify.setConversation_id(conversationId);
        messageDify.setUser(webhookVo.getBoId());
//        log.info("返回给dify的参数:【{}】", JSONObject.toJSONString(messageDify));

//        //5 其他：用户权限过滤需要缓存
//        String questionId = StringUtils.isEmpty(webhookVo.getQuestionId()) ? Constants.ZERO_STR : webhookVo.getQuestionId();
//        String feedbackId = LLMCallback.concatFeedbackId(webhookVo.getMessageRound(), questionId);
//        JSONObject authorization = new JSONObject();
//        authorization.put("userId", webhookVo.getBoId());
//        authorization.put("enterpriseId", webhookVo.getEnterpriseId());
//        authorization.put("groupId", webhookVo.getGroupId());
//        redisCache.setCacheObject(RedisConstants.FEEDBACK_ID_AUTHORIZATION + feedbackId, "", 10, TimeUnit.MINUTES);
//        Params params = new Params();
//        params.setFeedback_id(feedbackId);
//        params.setAuthorization(authorization);
//        //6 对话日志需要缓存
//        cacheFeedbackIdAndBoId(webhookVo,params);

        return messageDify;
    }

    public static String getKey(WebhookVo webhookVo) {
        return RedisConstants.DIFY_CONVERSATION_ID_KEY + webhookVo.getMessageRound() + ":" + webhookVo.getBoId();
    }

    /**
     * 2 核心接口-chatbot 通道
     * @param webhookVo    入参
     * @param digitalHuman 数字人参数
     * @param botChannel   通道参数
     */
    @Override
    public void webhookChatChannel(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        log.info(this.getClass().getName());
    }
}
