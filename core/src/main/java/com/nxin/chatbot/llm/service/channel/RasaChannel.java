package com.nxin.chatbot.llm.service.channel;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.HttpClientService;
import jakarta.annotation.Resource;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;


/**
 * 规则型-通道 Rasa
 * 2025-01-01 弃用
 * @author slj
 * @date 2023/08/25 09:52
 **/
@Service
@Data
@Slf4j
@EqualsAndHashCode(callSuper = false)
@Deprecated
public class RasaChannel extends AbstractChannel implements LLMChannel {

    @Resource
    private RedisCache redisCache;
    /**
     * 核心：会话接口
     *
     * @param webhookVo webhookVo
     * @return SysResult
     */
    @Override
    public SysResult<?> webhook(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        // 1、组合数据
        // 1.1payload 不为空 message = payload
        if (!StringUtils.isEmpty(webhookVo.getMessages().getPayload())) {
            webhookVo.setMessage(webhookVo.getMessages().getPayload());
        } else {
            // message = title
            webhookVo.setMessage(webhookVo.getMessages().getTitle());
        }
        String host = botChannel.getHost();
        String path = botChannel.getPath();
        String result = HttpClientService.doPostJson(host + path, null, JSON.toJSONString(webhookVo));
        log.info("【webhook】:【{}】：通道名：{},返回结果：{}", webhookVo.getTs(), botChannel.getName(), result);
        return SysResult.success(Constants.SUCCESS, "webhook success", handleResult(webhookVo, result));
    }

    /**
     * 处理返回结果
     *
     * @param webhookVo 问话参数
     * @param result    回复
     * @return 结果
     */
    public JSONArray handleResult(WebhookVo webhookVo, String result) {
        JSONObject customs = getCustoms(webhookVo);
        JSONArray res = JSON.parseArray(result);
        if (!res.isEmpty()) {
            for (int i = 0; i < res.size(); i++) {
                if (i == 0) {
                    res.getJSONObject(i).put("type", CallbackType.REPLY.getCode());
                    res.getJSONObject(i).put("messageRound", webhookVo.getMessageRound());
                    res.getJSONObject(i).put("questionId", webhookVo.getQuestionId());
                    continue;
                }
                JSONObject item = res.getJSONObject(i);
                if (item.containsKey("custom")) {
                    res.getJSONObject(0).put("custom", item.get("custom"));
                    res.getJSONObject(0).put("customs", customs);
                }
            }
        }
        //清理功能状态
        if (null != webhookVo.getMsgInput()) {
            JSONObject msgInput = JSONObject.parseObject(webhookVo.getMsgInput());
            if (msgInput.containsKey("functionCode")) {
                FunctionDetail functionWorking = redisCache.getCacheObject(RedisConstants.getRoundFunctionKey(webhookVo.getMessageRound()));
                if (null != functionWorking && msgInput.getString("functionCode").equals(functionWorking.getCode())) {
                    log.info("【轮次功能状态清理】roundId:[{}]", webhookVo.getMessageRound());
                    redisCache.deleteObject(RedisConstants.getRoundFunctionKey(webhookVo.getMessageRound()));
                }
            }
        }

        return res.size() > 1 ? JSONArray.parseArray(JSONArray.toJSONString(res.subList(0, 1))) : res;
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
