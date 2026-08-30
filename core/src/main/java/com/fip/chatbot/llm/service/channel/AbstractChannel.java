package com.nxin.chatbot.llm.service.channel;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.service.AsyncLLMService;
import com.nxin.chatbot.llm.service.channel.zxh.ZXHChatStreamResponseBase;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.llm.support.ChannelReplyTimingSupport;
import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sensitiveWord.support.ModerationConfigResolver;
import com.nxin.chatbot.sensitiveWord.service.SensitiveWordService;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import com.nxin.chatbot.sse.entity.PublishDTO;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.chatbot.sse.service.SsePushService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.Set;

@Service
@Slf4j
public abstract class AbstractChannel {
    public static final String ERROR_CONTENT = "服务器繁忙请稍后再试！";
    public static final String ERROR_CONTENT_2 = "模型正在努力生成.....请稍后在试";
    @Resource
    private RedisCache redisCache;
    @Resource
    public AsyncLLMService asyncLLMService;
    @Resource
    public SsePushService ssePushService;
    @Resource
    protected SensitiveWordService sensitiveWordService;
    @Resource
    private DigitalHumanService digitalHumanService;
    @Resource
    private ChannelReplyTimingSupport channelReplyTimingSupport;

    protected void markChannelRequestStart(WebhookVo webhookVo, BotChannel botChannel) {
        channelReplyTimingSupport.markRequestStart(webhookVo, botChannel, getClass().getSimpleName());
    }

    private static final Set<CallbackType> ZNT_BYPASS_PUSH_EVENTS = EnumSet.of(
            CallbackType.GENERATING,
            CallbackType.CAPTION,
            CallbackType.REPLY,
            CallbackType.FINISH
    );

    public void runNextFinish(WebhookVo webhookVo, String content, SSEChannel sseChannel) {
        runNextFinish(webhookVo, content, sseChannel, null);
    }

    public void runNextFinish(WebhookVo webhookVo, String content, SSEChannel sseChannel, DigitalHuman digitalHuman) {
        runNextStepWithZntBypass(webhookVo, CallbackType.GENERATING, Scope.USER, ContentType.TEXT.getCode(), content, 0, sseChannel, digitalHuman);
        runNextStepWithZntBypass(webhookVo, CallbackType.END, Scope.USER, ContentType.TEXT.getCode(), null, 0, sseChannel, digitalHuman);
        runNextStepWithZntBypass(webhookVo, CallbackType.REPLY, Scope.USER, ContentType.MARKDOWN.getCode(), content, 100, sseChannel, digitalHuman);
        runNextStepWithZntBypass(webhookVo, CallbackType.FINISH, Scope.USER, ContentType.TEXT.getCode(), null, 300, sseChannel, digitalHuman);
    }

    /**
     * BYPASS：SSE + 智农通/im-hook 双推（对齐 {@link com.nxin.chatbot.llm.service.impl.AsyncLLMServiceImpl handleZxh2ChatCallback}）。
     */
    public void runNextStepWithZntBypass(
            WebhookVo webhookVo,
            CallbackType event,
            Scope scope,
            String contentType,
            String content,
            long sleepMs,
            SSEChannel sseChannel,
            DigitalHuman digitalHuman
    ) {
        runNextStepMessageByChannel(webhookVo, event, scope, contentType, content, sleepMs, sseChannel);
        if (!shouldPushToZnt(webhookVo, sseChannel, event)) {
            return;
        }
        String pushText = content;
        if (CallbackType.REPLY.equals(event) && StringUtils.isNotEmpty(content)) {
            String agentCode = ModerationConfigResolver.resolveDigitalHumanCode(digitalHuman, webhookVo);
            pushText = filterAnswerForChannel(webhookVo, content, agentCode);
        }
        ReplyData replyData = ReplyData.handleReplyData(webhookVo, pushText, event.getCode());
        if (StringUtils.isNotEmpty(contentType)) {
            replyData.setTextType(contentType);
        }
        asyncLLMService.sendModelReplyToZnt(replyData);
    }

    private boolean shouldPushToZnt(WebhookVo webhookVo, SSEChannel sseChannel, CallbackType event) {
        if (!SSEChannel.BYPASS.equals(sseChannel) || !ZNT_BYPASS_PUSH_EVENTS.contains(event)) {
            return false;
        }
        if (StringUtils.isEmpty(webhookVo.getCode())) {
            return false;
        }
        if (StringUtils.isNotEmpty(webhookVo.getHumanCode())) {
            return true;
        }
        try {
            DigitalHuman human = digitalHumanService.getDigitalHumanCacheByAccountId(Long.parseLong(webhookVo.getCode()));
            return human != null && human.getAccountId() != null;
        } catch (NumberFormatException ex) {
            log.warn("[znt-bypass] invalid webhookVo.code={}", webhookVo.getCode());
            return false;
        }
    }

    /** use {@link #runNextFinish(WebhookVo, String, SSEChannel, DigitalHuman)} for OpenClaw bypass */
    public void runNextFinishLegacyOnly(WebhookVo webhookVo, String content, SSEChannel sseChannel) {
        runNextStepMessageByChannel(webhookVo, CallbackType.GENERATING, Scope.USER, ContentType.TEXT.getCode(), content, 0, sseChannel);
        runNextStepMessageByChannel(webhookVo, CallbackType.END, Scope.USER, ContentType.TEXT.getCode(), null, 0, sseChannel);
        runNextStepMessageByChannel(webhookVo, CallbackType.REPLY, Scope.USER, ContentType.MARKDOWN.getCode(), content, 100, sseChannel);
        runNextStepMessageByChannel(webhookVo, CallbackType.FINISH, Scope.USER, ContentType.TEXT.getCode(), null, 300, sseChannel);
    }

    /**
     * ZXH2 通道 reply 事件发布前审核（与 {@link SensitiveWordService#filterAnswerBeforePublish} 一致）。
     */
    protected String filterAnswerForChannel(WebhookVo webhookVo, String rawAnswer, String humanCode) {
        return sensitiveWordService.filterAnswerBeforePublish(rawAnswer, webhookVo, humanCode);
    }

    public JSONObject getCustoms(WebhookVo webhookVo) {
        String key = RedisConstants.getFeedbackIdKey(LLMCallback.concatFeedbackId(webhookVo.getMessageRound(), webhookVo.getQuestionId()));
        String value = redisCache.getCacheObject(key);
        log.info("[humanCode缓存-取]-{}-{}", key, value);
        // @逻辑补充humanCode
        JSONObject custom = new JSONObject();
        if (null != value) {
            String[] codeAndChannel = value.split("#");
            custom.put("humanCode", codeAndChannel[0]);
            custom.put("sseChannel", codeAndChannel[1]);
        }
        return custom;
    }


    public void runStepReplyZnt(WebhookVo webhookVo, String text, long sleepTime, int step, String backType, String from) {
        try {
            Thread.sleep(sleepTime);
        } catch (InterruptedException e) {
            log.error("线程休眠异常，阶段={},异常信息={}", step, e.getLocalizedMessage());
        }
        ReplyData replyData = ReplyData.handleReplyData(webhookVo, text, backType);
        log.info("【{}】step:{},问题：{},time:{}", from, step, webhookVo.getMessages().getTitle(), System.currentTimeMillis());
        asyncLLMService.sendModelReplyToZnt(replyData);
    }

    public void runNextStepMessageByChannel(WebhookVo webhookVo, CallbackType event, Scope scope, String type, String content, long sleepTime, SSEChannel channel) {
        if (sleepTime > 0) {
            try {
                Thread.sleep(sleepTime);
            } catch (InterruptedException e) {
                log.error("线程休眠异常，event={},异常信息={}", event, e.getLocalizedMessage());
            }
        }
//        log.info("runNextStep:{},回复：{},time:{}", event, content, System.currentTimeMillis());
        this.sendSSEMessageByChannel(webhookVo, event, scope, type, content, channel);
    }

    public void runNextStepMessageByChannel2(PublishDTO publishDTO, SSEChannel channel, long sleepTime) {
        if (sleepTime > 0) {
            try {
                Thread.sleep(sleepTime);
            } catch (InterruptedException e) {
                log.error("线程休眠异常，event={},异常信息={}", publishDTO.getContent().getEvent(), e.getLocalizedMessage());
            }
        }
//        log.info("runNextStep:{},回复：{},time:{}", event, content, System.currentTimeMillis());
        this.sendSSEMessageByChannel2(publishDTO, channel);
    }

    public void sendSSEMessageByChannel(WebhookVo webhookVo, CallbackType event, Scope scope, String type, String content, SSEChannel channel) {
        String conversationId = channel.equals(SSEChannel.BYPASS) ? webhookVo.getMessageRound() : webhookVo.getConversationId();
        ChatChannelEvent channelEvent = new ChatChannelEvent(
                event.getCode(),
                System.currentTimeMillis(),
                webhookVo.getQuestionId(),
                conversationId,
                webhookVo.getHumanCode(),
                type,
                content,
                webhookVo.getPosition(),
                Long.parseLong(System.currentTimeMillis() + ""),
                webhookVo.getHasSensitive()
        );
        if (event.getCode().equals(CallbackType.CAPTION_SEARCH.getCode()) && null != webhookVo.getCaptionSearchItem()) {
            channelEvent.setSearchResult(webhookVo.getCaptionSearchItem().getSearch_result());
        }
        ssePushService.push(channel, webhookVo.getQuestionId(), channelEvent);
    }

    /**
     * 快速通道等结构化辅助 SSE：携带 {@link ChatChannelEvent} 分字段载荷，不推智农通。
     */
    public void pushAuxChannelEvent(WebhookVo webhookVo, SSEChannel channel, ChatChannelEvent auxEvent) {
        if (auxEvent == null || webhookVo == null || channel == null) {
            return;
        }
        String conversationId = channel.equals(SSEChannel.BYPASS) ? webhookVo.getMessageRound() : webhookVo.getConversationId();
        auxEvent.setTime(System.currentTimeMillis());
        auxEvent.setQuestionId(webhookVo.getQuestionId());
        auxEvent.setConversationId(conversationId);
        auxEvent.setHumanCode(webhookVo.getHumanCode());
        auxEvent.setPosition(webhookVo.getPosition());
        auxEvent.setCreateTime(System.currentTimeMillis());
        auxEvent.setContainsSensitiveWord(webhookVo.getHasSensitive());
        if (StringUtils.isEmpty(auxEvent.getType()) && StringUtils.isNotEmpty(auxEvent.getEvent())) {
            auxEvent.setType(auxEvent.getEvent());
        }
        ssePushService.push(channel, webhookVo.getQuestionId(), auxEvent);
    }

    public void sendSSEMessageByChannel2(PublishDTO publishDTO, SSEChannel channel) {
        ssePushService.push(channel, publishDTO.getTarget(), publishDTO.getContent());
    }

    public PublishDTO getPublishDTO(WebhookVo webhookVo, CallbackType event, Scope scope, ZXHChatStreamResponseBase streamResponseBase) {
        PublishDTO publishDTO = new PublishDTO();
        publishDTO.setTitle(event.getName());
        publishDTO.setScope(scope);
        publishDTO.setTarget(webhookVo.getQuestionId());
        ChatChannelEvent channelEvent = new ChatChannelEvent(
                event.getCode(),
                System.currentTimeMillis(),
                webhookVo.getQuestionId(),
                webhookVo.getConversationId(),
                webhookVo.getHumanCode(),
                streamResponseBase.getContent_type(),
                streamResponseBase.getContent(),
                webhookVo.getPosition(),
                Long.parseLong(System.currentTimeMillis() + ""),
                webhookVo.getHasSensitive()
        );
        // zxh2.0 流式
        channelEvent.setId(null != streamResponseBase.getId() ? streamResponseBase.getId() : webhookVo.getQuestionId() + "_1");
        // 如果classId 不为空 则设置classId
        if (null != streamResponseBase.getClassId()) {
            channelEvent.setClassId(streamResponseBase.getClassId());
        }
        if (null != streamResponseBase.getAsyncTask()) {
            channelEvent.setAsyncTask(streamResponseBase.getAsyncTask());
            channelEvent.setAsyncCount(streamResponseBase.getAsyncTask().size());
        }
        if (event.getCode().equals(CallbackType.CAPTION_SEARCH.getCode()) && null != streamResponseBase.getSearch_result()) {
            channelEvent.setSearchResult(streamResponseBase.getSearch_result());
        }
        if (null != streamResponseBase.getCaption()) {
            channelEvent.setCaption(streamResponseBase.getCaption());
        }
        publishDTO.setContent(channelEvent);
        return publishDTO;
    }

    public ChatChannelEvent getChatChannelEvent(WebhookVo webhookVo, CallbackType event, String type, ZXHChatStreamResponseBase streamResponse, SSEChannel channel) {
        String conversationId = channel.equals(SSEChannel.BYPASS) ? webhookVo.getMessageRound() : webhookVo.getConversationId();
        ChatChannelEvent endChatChannelEvent = new ChatChannelEvent(
                event.getCode(),
                System.currentTimeMillis(),
                webhookVo.getQuestionId(),
                conversationId,
                webhookVo.getHumanCode(),
                type,
                streamResponse.getContent(),
                webhookVo.getPosition(),
                Long.parseLong(System.currentTimeMillis() + ""),
                webhookVo.getHasSensitive()
        );

        return endChatChannelEvent;
    }
}
