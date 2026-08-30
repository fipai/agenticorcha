package com.nxin.chatbot.llm.service.channel;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.llm.kimi.dao.DigitalHumanKimiFileDao;
import com.nxin.chatbot.llm.kimi.domain.DigitalHumanKimiFile;
import com.nxin.chatbot.llm.kimi.tools.RoleEnum;
import com.nxin.chatbot.llm.kimi.service.KimiService;
import com.nxin.chatbot.llm.kimi.tools.ChatCompletionMessage;
import com.nxin.chatbot.llm.kimi.tools.ChatCompletionRequest;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.service.LLMChannel;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * kimi-通道
 *
 * @author slj
 * @date 2024/06/14 10:50
 **/
@Service
@Slf4j
public class KimiChannel extends AbstractChannel implements LLMChannel {

    @Resource
    private KimiService kimiService;
    @Resource
    private RedisCache redisCache;

    @Resource
    DigitalHumanKimiFileDao digitalHumanKimiFileDao;

    /**
     * 核心：会话接口
     *
     * @param webhookVo 参数
     * @return 聊天返回
     */
    @Override
    public SysResult<?> webhook(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        //1、组合参数
        ChatCompletionRequest chatCompletionRequest = handleParams(webhookVo, digitalHuman);
        //2、发送请求
        log.info("模型参数：{}", JSON.toJSONString(chatCompletionRequest));
        kimiService.asyncChatMessage(webhookVo, chatCompletionRequest, botChannel, digitalHuman);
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

    private ChatCompletionRequest handleParams(WebhookVo webhookVo, DigitalHuman digitalHuman) {
        //1 聊天记录处理
        //1.1 基础上下文-数字人定义
        final List<ChatCompletionMessage> messages = new ArrayList<>(List.of(
                new ChatCompletionMessage(RoleEnum.system.name(), digitalHuman.getDefinition())
        ));
        // 1.2 扩展文件
        DigitalHumanKimiFile digitalHumanKimiFile = digitalHumanKimiFileDao.selectByPrimaryKey(digitalHuman.getCode());
        if (null != digitalHumanKimiFile && StringUtils.isNotEmpty(digitalHumanKimiFile.getId())) {
            String fileContent = kimiService.getKimiFileContent(digitalHumanKimiFile.getId(), digitalHuman.getAppKey());
            if (null != fileContent) {
                messages.add(new ChatCompletionMessage(RoleEnum.system.name(), fileContent));
            }
        }
        //1.3 组合问题
        ChatCompletionMessage query = new ChatCompletionMessage(RoleEnum.user.name(), webhookVo.getMessages().getTitle());
        //1.4 历史记录获取
        List<ChatCompletionMessage> history = redisCache.getCacheObject(RedisConstants.getKimiRoundKey(webhookVo.getMessageRound(), webhookVo.getBoId()));
        if (null != history) {
            history.add(query);
        } else {
            //补充问题及回复
            history = List.of(query);
        }
        //缓存有效期5分钟
        redisCache.setCacheObject(RedisConstants.getKimiRoundKey(webhookVo.getMessageRound(), webhookVo.getBoId()), history, 5L, TimeUnit.MINUTES);
        messages.addAll(history);
        //1.5 补充问题
        messages.add(query);

        return new ChatCompletionRequest(
                digitalHuman.getModelName(),
                messages,
                1000,
                0.3f,
                1
        );
    }

    /**
     * 2 核心：  会话接口 -ChatChannel 聊天通道
     * @param webhookVo    入参
     * @param digitalHuman 数字人参数
     * @param botChannel   通道参数
     */
    @Override
    public void webhookChatChannel(WebhookVo webhookVo, DigitalHuman digitalHuman, BotChannel botChannel) {
        markChannelRequestStart(webhookVo, botChannel);
        //1、组合参数
        ChatCompletionRequest chatCompletionRequest = handleParamsChatChannel(webhookVo, digitalHuman);
        //2、发送请求
        log.info("模型参数：{}", JSON.toJSONString(chatCompletionRequest));
        kimiService.getAsyncStreamByChatChannel(webhookVo, chatCompletionRequest, botChannel, digitalHuman);
    }

    private ChatCompletionRequest handleParamsChatChannel(WebhookVo webhookVo, DigitalHuman digitalHuman) {
        //1 聊天记录处理
        //1.1 基础上下文-数字人定义
        final List<ChatCompletionMessage> messages = new ArrayList<>(List.of(
                new ChatCompletionMessage(RoleEnum.system.name(), digitalHuman.getDefinition())
        ));
        // 1.2 扩展文件
        DigitalHumanKimiFile digitalHumanKimiFile = digitalHumanKimiFileDao.selectByPrimaryKey(digitalHuman.getCode());
        if (null != digitalHumanKimiFile && StringUtils.isNotEmpty(digitalHumanKimiFile.getId())) {
            String fileContent = kimiService.getKimiFileContent(digitalHumanKimiFile.getId(), digitalHuman.getAppKey());
            if (null != fileContent) {
                messages.add(new ChatCompletionMessage(RoleEnum.system.name(), fileContent));
            }
        }
        //1.3 组合问题
        ChatCompletionMessage query = new ChatCompletionMessage(RoleEnum.user.name(), webhookVo.getMessages().getTitle());
        //1.4 历史记录获取
        List<ChatCompletionMessage> history = redisCache.getCacheObject(RedisConstants.getKimiConversationKey(webhookVo.getConversationId()));
        if (null != history) {
            history.add(query);
        } else {
            //补充问题及回复
            history = List.of(query);
        }
        //缓存有效期10分钟
        redisCache.setCacheObject(RedisConstants.getKimiConversationKey(webhookVo.getConversationId()), history, 10L, TimeUnit.MINUTES);
        messages.addAll(history);
        //1.5 补充问题
        messages.add(query);

        return new ChatCompletionRequest(
                digitalHuman.getModelName(),
                messages,
                1000,
                0.3f,
                1
        );
    }
}
