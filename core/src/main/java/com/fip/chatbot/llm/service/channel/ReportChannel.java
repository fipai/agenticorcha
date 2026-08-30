package com.nxin.chatbot.llm.service.channel;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import com.nxin.chatbot.llm.domain.*;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.OkHttpClientManager;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.nxin.common.constants.Constants.*;

/**
 * 报告-通道
 *
 * @author slj
 * @date 2024/06/38 18:38
 **/
@Service
@Slf4j
public class ReportChannel extends AbstractChannel implements LLMChannel {
    public static final String REPORT_CALLBACK_API = ConfigService.getAppConfig().getProperty("app.reportcallbackApi", "https://chatapi.t.nxin.com/api/portal/v1/llm/qa/report/callback");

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
        JSONObject reportParams = handleParams(webhookVo);
        //2、发送请求
        String host = botChannel.getHost();
        String path = botChannel.getPath();
        redisCache.setCacheObject(RedisConstants.getWebhookVoByFeedbackIdKey(LLMCallback.concatFeedbackId(webhookVo.getConversationId(),webhookVo.getQuestionId())),webhookVo , 20, TimeUnit.MINUTES);
//        String result = HttpClientService.doPostJson(host + path, null, JSON.toJSONString(reportParams));
        String result = null;
        try {
            result = OkHttpClientManager.postRequest(host + path, JSON.toJSONString(reportParams), null, 6000);
        } catch (Exception e) {
            log.error("【report模型调用异常】{}", e.getMessage());
        }

        log.info("【report模型】参数：{}", JSON.toJSONString(reportParams));
        log.info("【webhook】:【{}】：通道名：{},用户参数：{}，conversation_id:{}, feedback_id：{},返回结果：{}",
                webhookVo.getTs(), botChannel.getName(),
                reportParams.get("input"),
                reportParams.get("conversation_id"),
                reportParams.get("feedback_id"),
                result
        );
//        if (!JSONObject.parse(result).containsKey("code")) {
//            log.error("【模型调用异常】:时间【{}】：通道名：{},参数：{}", webhookVo.getTs(), botChannel.getName(), reportParams.get("feedback_id"));
//        }
        //3、组合结果
        List<ReplyData> res = handleResult(result, webhookVo, reportParams);
        return SysResult.success(res);
    }
    private JSONObject handleParams(WebhookVo webhookVo) {
        JSONObject reportParams = new JSONObject();

        //1 拼接 回调字符串
        String questionId = StringUtils.isEmpty(webhookVo.getQuestionId()) ? Constants.ZERO_STR : webhookVo.getQuestionId();
        String feedbackId = LLMCallback.concatFeedbackId(webhookVo.getMessageRound(), questionId);
        reportParams.put("feedback_id", feedbackId);
        String conversation = redisCache.getCacheObject(RedisConstants.getReportConversationIdByRoundIdKey(webhookVo.getMessageRound()));
        // 2 type 参数 1-新增 2-继续     content 内容
        if (null != conversation) {
            String content = "";
            if (!StringUtils.isEmpty(webhookVo.getMessages().getPayload())) {
                content = webhookVo.getMessages().getPayload();
            } else {
                // content = title
                content = webhookVo.getMessages().getTitle();
            }
            reportParams.put("type", 2);
            reportParams.put("content", content);
            reportParams.put("conversation_id", conversation);
        } else {
            reportParams.put("type", 1);
            reportParams.put("content", "启动");
            reportParams.put("conversation_id", "");

        }
        // 3 input 参数处理
        JSONObject input = new JSONObject(4);
        input.put("user_id", Long.parseLong(webhookVo.getBoId()));
        input.put("org_id", Long.parseLong(webhookVo.getEnterpriseId()));
        input.put("group_id", Long.parseLong(webhookVo.getGroupId()));
        //场级id
        if (StringUtils.isNotEmpty(webhookVo.getFactoryId()) && null != webhookVo.getSystems()) {
            String factoryKey = webhookVo.getFactoryKey();
            if (!SPRING_PROFILES_ACTIVE.equals("pro") && "pigFarmId".equals(factoryKey)) {
                input.put(factoryKey, Long.parseLong(DEFAULT_PIG_FARM_ID));
            } else {

                if (webhookVo.getFactoryId().equals(DEFAULT_PIG_FARM_ID) && "pigFarmId".equals(factoryKey)) {
                    //数智猪场替换为：羌都米兰猪业一场二区 2105111119200001077
                    input.put(factoryKey, Long.parseLong(TRANSFER_PIG_FARM_ID));
                } else {
                    input.put(factoryKey, Long.parseLong(webhookVo.getFactoryId()));
                }
            }
        }
        reportParams.put("input", input);
        // 4  callback_url
        reportParams.put("callback_url", REPORT_CALLBACK_API);
//        cacheFeedbackIdAndBoId(webhookVo, reportParams);
        return reportParams;
    }

    /**
     * 处理返回结果
     *
     * @param result       回复
     * @param webhookVo    参数
     * @param reportParams 报告模型参数
     * @return 结果
     */
    public List<ReplyData> handleResult(String result, WebhookVo webhookVo, JSONObject reportParams) {
        log.info("【报告模型】返回结果：{}", result);
        List<ReplyData> res = new ArrayList<>(1);
        ReplyData replyData = new ReplyData();
        JSONObject customs = getCustoms(webhookVo);
        replyData.setCustoms(customs);
        replyData.setRecipient_id(webhookVo.getSender());
        replyData.setType(CallbackType.CAPTION.getCode());
        replyData.setMessageRound(webhookVo.getMessageRound());
        replyData.setQuestionId(webhookVo.getQuestionId());
//        replyData.setText("模型开始生成中....");
        replyData.setText("");
        SSEChannel sseChannel = SSEChannel.getChannel(customs.getString("sseChannel"));
        if (StringUtils.isNotEmpty(result)) {
            JSONObject response = JSONObject.parseObject(result);
            if (response.getIntValue("code") != 0) {
                replyData.setText(ERROR_CONTENT_2);
                replyData.setType(CallbackType.REPLY.getCode());
                if (reportParams.getIntValue("type") == 1) {
                    redisCache.deleteObject(RedisConstants.getRoundFunctionKey(webhookVo.getMessageRound()));
                }

                runNextFinish(webhookVo, ERROR_CONTENT_2, sseChannel);
                runStepReplyZnt(webhookVo, "finish", 600, 6, CallbackType.CAPTION.getCode(), "Report");
            } else {
                String conversationId = response.getJSONObject("data").getString("conversation_id");
                replyData.setText("");
                redisCache.setCacheObject(RedisConstants.getReportConversationIdByRoundIdKey(webhookVo.getMessageRound()), conversationId, 1L, TimeUnit.HOURS);
                redisCache.setCacheObject(RedisConstants.getReportFeedbackIdByConversationIdKey(conversationId), reportParams.getString("feedback_id"), 1L, TimeUnit.HOURS);
            }
        } else {
            replyData.setText(ERROR_CONTENT_2);
            replyData.setType(CallbackType.REPLY.getCode());
            if (reportParams.getIntValue("type") == 1) {
                redisCache.deleteObject(RedisConstants.getRoundFunctionKey(webhookVo.getMessageRound()));
            }
            runNextFinish(webhookVo, ERROR_CONTENT_2, sseChannel);
            runStepReplyZnt(webhookVo, "finish", 600, 6, CallbackType.CAPTION.getCode(), "Report");
        }
        res.add(replyData);
        return res;
    }



    private void cacheFeedbackIdAndBoId(WebhookVo webhookVo, JSONObject params) {
        try {
            if (null == webhookVo || StringUtils.isBlank(webhookVo.getBoId())) {
                return;
            }
            redisCache.setCacheObject(RedisConstants.FEEDBACK_ID_BO_ID + params.get("feedback_id"), webhookVo.getBoId(), 1L, TimeUnit.HOURS);
        } catch (RuntimeException e) {
            log.error("cacheFeedbackIdAndBoId() error msg:【{}】", e.getMessage());
        }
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
