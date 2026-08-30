package com.nxin.chatbot.llm.service.impl;

import cn.dbn.userCenter.domain.UserArchive;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisService;
import com.nxin.chatbot.common.user.UserService;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.service.DigitalHumanService;
import com.nxin.chatbot.llm.dao.ChatStageDetailDao;
import com.nxin.chatbot.llm.dao.ChatStageListDao;
import com.nxin.chatbot.llm.domain.ChatStageDetail;
import com.nxin.chatbot.llm.domain.ChatStageList;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.service.ChatStageDetailService;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.constants.Constants;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * @Description: TODO
 * @Author: wenyongyuan
 * @Date: 2024/3/20
 **/
@Service
@Slf4j
public class ChatStageDetailServiceImpl implements ChatStageDetailService {

    @Lazy
    @Resource
    private RedisService redisService;
    @Resource
    private ChatStageListDao chatStageListDao;
    @Resource
    private ChatStageDetailDao chatStageDetailDao;
    @Resource
    private DigitalHumanService digitalHumanService;
    @Resource
    private UserService userService;



   public void batchInsertDetail(List<ChatStageDetail> list){
       // 根据轮次 和人员id分类
       if (CollectionUtils.isEmpty(list)){
           return;
       }
       // boId和message round分组
       Map<String, List<ChatStageDetail>> map = list.stream().collect(
               Collectors.groupingBy(
                       item -> item.getMessageRound() + '-' + item.getBoId()
               ));
       for (List<ChatStageDetail> value : map.values()) {
           if (CollectionUtils.isEmpty(value)){
               return;
           }
           long questionCount = value.stream().filter(item -> item.getContentType() == 1).count();
           ChatStageDetail minDetail = value.stream().min(Comparator.comparing(ChatStageDetail::getCallbackTimestamp)).orElse(null);
           Long callbackTimestamp = minDetail.getCallbackTimestamp();
           if (null == callbackTimestamp){
               log.warn("callbackTimestamp 为空，minDetail：【{}】 ", minDetail);
               return;
           }
           ChatStageList nearestParam = new ChatStageList();
           nearestParam.setStartTimestamp(callbackTimestamp);
           nearestParam.setMessageRound(minDetail.getMessageRound());
           nearestParam.setBoId(minDetail.getBoId());
           ChatStageList nearest = chatStageListDao.selectNearest(nearestParam);
           // 没有 新增一个list
           if (null == nearest) {
               ChatStageList chatStageList = packageStageListItem(minDetail, callbackTimestamp, (int) questionCount);
               Long boId = chatStageList.getBoId();
               // 查询用户信息
               UserArchive userInfo = userService.getUserInfo(boId);
               chatStageList.setUserName(userService.getName(userInfo));
               chatStageList.setUserIcon(userService.getImage(userInfo));
               chatStageListDao.insertSelective(chatStageList);
               Long id = chatStageList.getId();
               // 设置 listid
               value.forEach(item -> item.setListId(id));
           } else {
               Integer itemCount = nearest.getQuestionCount();
               if (null == itemCount) {
                   itemCount = 0;
               }
               ChatStageList updateList = new ChatStageList().setId(nearest.getId()).setQuestionCount((int) (itemCount + questionCount));
               if (StringUtils.isBlank(nearest.getConversationId()) && StringUtils.isNotBlank(minDetail.getConversationId())) {
                   updateList.setConversationId(minDetail.getConversationId());
               }
               chatStageListDao.updateByPrimaryKeySelective(updateList);
               value.forEach(item -> item.setListId(nearest.getId()));
           }
       }
       chatStageDetailDao.batchInsert(list);

    }

    public void rightPushToQueue(ChatStageDetail chatStageDetail){
       redisService.listRightPush(RedisConstants.CALLBACK_DETAIL_TEMPORARY_QUEUE , JSONObject.toJSONString(chatStageDetail));
    }


    @Async("asyncServiceExecutor")
    public void pushThoughtProcessToQueue(LLMCallback llmCallback, Integer channelIndex) {
        try {
            String roundId = LLMCallback.getRoundId(llmCallback.getFeedback_id());
            String questionId = LLMCallback.getQuestionId(llmCallback.getFeedback_id());
            int contentType = Constants.CONTENT_TYPE_OF_THOUGHT;
            String type = llmCallback.getType();
            if (type.equals(CallbackType.REPLY.getCode())) {
                contentType = Constants.CONTENT_TYPE_OF_ANSWER;
            }
            // 只处理caption 和 reply finish暂时不处理
            if (type.equals(CallbackType.CAPTION.getCode()) || type.equals(CallbackType.REPLY.getCode())) {
                ChatStageDetail chatStageDetail = new ChatStageDetail();
                chatStageDetail.setContent(llmCallback.getContent());
                chatStageDetail.setMessageRound(roundId);
                chatStageDetail.setQuestionId(questionId);
                chatStageDetail.setCallbackType(llmCallback.getType());
                chatStageDetail.setCallbackTimestamp(System.currentTimeMillis());
                chatStageDetail.setContentType(contentType);
                chatStageDetail.setChannelIndex(channelIndex);
                String conversationId = llmCallback.getConversation_id();
                if (StringUtils.isNotBlank(conversationId)){
                    chatStageDetail.setConversationId(conversationId);
                }
                String feedbackId = llmCallback.getFeedback_id();
                DigitalHuman digitalHumanCacheByFeedbackId = digitalHumanService.getChannelDigitalHumanCacheByFeedbackId(feedbackId);
                if (digitalHumanCacheByFeedbackId != null) {
                    chatStageDetail.setHumanCode(digitalHumanCacheByFeedbackId.getCode());
                    chatStageDetail.setHumanName(digitalHumanCacheByFeedbackId.getName());
                }
                WebhookVo webhookVo = this.getFeedbackQuestionWebhookVo(feedbackId);
                if (webhookVo != null) {
                    // groupId/enterpriseId/factoryId 可能为 ""，须用 isNotBlank，避免 Long.valueOf 抛 NumberFormatException
                    if (StringUtils.isNotBlank(webhookVo.getGroupId())) {
                        chatStageDetail.setGroupId(Long.valueOf(webhookVo.getGroupId()));
                    }
                    if (StringUtils.isNotBlank(webhookVo.getEnterpriseId())) {
                        chatStageDetail.setEnterpriseId(Long.valueOf(webhookVo.getEnterpriseId()));
                    }
                    if (StringUtils.isNotBlank(webhookVo.getFactoryId())) {
                        chatStageDetail.setFactoryId(Long.valueOf(webhookVo.getFactoryId()));
                    }
                }
                chatStageDetail.setBoId(getBoIdByFeedbackIdFromCache(feedbackId));
                this.rightPushToQueue(chatStageDetail);
            }
        } catch (RuntimeException e) {
            log.error("将思考过程发送到队列异常, msg:【{}】", e.getMessage());
        }
    }

    @Async("asyncServiceExecutor")
    public void asyncPushQuestionToQueue(WebhookVo webhookVo, Integer channelIndex) {
        try {
            String roundId = webhookVo.getMessageRound();
            String questionId = webhookVo.getQuestionId();
            int contentType = Constants.CONTENT_TYPE_OF_QUESTION;
            ChatStageDetail chatStageDetail = new ChatStageDetail();
            chatStageDetail.setContent(JSONObject.toJSONString(webhookVo.getMessages()));
            chatStageDetail.setMessageRound(roundId);
            chatStageDetail.setQuestionId(questionId);
            chatStageDetail.setChannelIndex(channelIndex);
            chatStageDetail.setCallbackType("question");
            chatStageDetail.setCallbackTimestamp(System.currentTimeMillis());
            chatStageDetail.setContentType(contentType);
            chatStageDetail.setBoId(Long.valueOf(webhookVo.getBoId()));
            if (StringUtils.isNotBlank(webhookVo.getGroupId())){
                chatStageDetail.setGroupId(Long.valueOf(webhookVo.getGroupId()));
            }
            if (StringUtils.isNotBlank(webhookVo.getEnterpriseId())){
                chatStageDetail.setEnterpriseId(Long.valueOf(webhookVo.getEnterpriseId()));
            }
            if (StringUtils.isNotBlank(webhookVo.getFactoryId())){
                chatStageDetail.setFactoryId(Long.valueOf(webhookVo.getFactoryId()));
            }
            String conversationId = webhookVo.getConversationId();
            if (StringUtils.isNotBlank(conversationId)){
                chatStageDetail.setConversationId(conversationId);
            }
            String feedbackId = LLMCallback.concatFeedbackId(webhookVo.getMessageRound(), webhookVo.getQuestionId());
            DigitalHuman digitalHumanCacheByFeedbackId = digitalHumanService.getChannelDigitalHumanCacheByFeedbackId(feedbackId);
            if (digitalHumanCacheByFeedbackId != null) {
                chatStageDetail.setHumanCode(digitalHumanCacheByFeedbackId.getCode());
                chatStageDetail.setHumanName(digitalHumanCacheByFeedbackId.getName());
            }
            this.setBoIdOfFeedbackId(webhookVo);
            this.setFeedbackQuestionWebhookVo(feedbackId, webhookVo);
            this.rightPushToQueue(chatStageDetail);
        } catch (RuntimeException e) {
            log.error("将问题发送到队列异常, msg:【{}】", e.getMessage());
        }
    }

    @Override
    public int deleteByListId(Long listId) {
       return chatStageDetailDao.deleteByListId(listId);
    }


    private void setFeedbackQuestionWebhookVo(String feedbackId, WebhookVo webhookVo) {
        String cacheKey = RedisConstants.FEEDBACKID_QUESTION_WEBHOOK_VO + feedbackId;
        redisService.set(cacheKey, JSONObject.toJSONString(webhookVo), 10L, TimeUnit.MINUTES);
    }

    private WebhookVo getFeedbackQuestionWebhookVo(String feedbackId) {
        String cacheKey = RedisConstants.FEEDBACKID_QUESTION_WEBHOOK_VO + feedbackId;
        Object o = redisService.get(cacheKey);
        if (o != null){
            return JSONObject.parseObject(o.toString(), WebhookVo.class);
        }
        return null;
    }

    public void leftPopFromQueueAndConsume() {
        ArrayList<Object> objects = new ArrayList<>();
        // redis 版本比较低 只能一个一个获取
        for (int i = 0; i < 200; i++) {
            Object o = redisService.listLeftPopSingle(RedisConstants.CALLBACK_DETAIL_TEMPORARY_QUEUE);
            if (null == o){
                break;
            }
            objects.add(o);
        }
        if (CollectionUtils.isEmpty(objects)) {
            return;
        }
        List<ChatStageDetail> list = objects.stream().map(item -> JSONObject.parseObject(item.toString(), ChatStageDetail.class)).toList();
        this.batchInsertDetail(list);
    }


    private ChatStageList packageStageListItem(ChatStageDetail minDetail, Long callbackTimestamp, int questionCount) {
        String content = minDetail.getContent();
        if (content.length() > 100) {
            content = content.substring(0, 100);
        }
        ChatStageList chatStageList = new ChatStageList().setBoId(minDetail.getBoId())
                .setMessageRound(minDetail.getMessageRound())
                .setQuestionId(minDetail.getQuestionId())
                .setTitle(content)
                .setCreateTime(new Date())
                .setStartTimestamp(callbackTimestamp)
                .setQuestionCount(questionCount)
                .setHumanCode(minDetail.getHumanCode())
                .setHumanName(minDetail.getHumanName());
        String conversationId = minDetail.getConversationId();
        if (StringUtils.isNotBlank(conversationId)){
            chatStageList.setConversationId(conversationId);
        }
        if (minDetail.getGroupId() != null){
            chatStageList.setGroupId(minDetail.getGroupId());
        }
        if (minDetail.getEnterpriseId()!= null){
           chatStageList.setEnterpriseId(minDetail.getEnterpriseId());
        }
        if (minDetail.getFactoryId()!= null){
            chatStageList.setFactoryId(minDetail.getFactoryId());
        }
        return chatStageList;
    }

    /**
     * 从缓存中根据feedbackId获取boId
     * @param feedbackId
     * @return
     */
    private Long getBoIdByFeedbackIdFromCache(String feedbackId) {
        Object cacheObject = redisService.get(RedisConstants.FEEDBACK_ID_BO_ID + feedbackId);
        if (cacheObject != null && StringUtils.isNotBlank(cacheObject.toString())) {
            return Long.valueOf(cacheObject.toString());
        }
        return 0L;
    }

    /**
     * 设置feedbackId和boId缓存
     * @param webhookVo
     */
    private void setBoIdOfFeedbackId(WebhookVo webhookVo) {
        String boId = webhookVo.getBoId();
        if (StringUtils.isBlank(boId)) {
            return;
        }
        String messageRound = webhookVo.getMessageRound();
        String questionId = webhookVo.getQuestionId();
        if (StringUtils.isBlank(messageRound) || StringUtils.isBlank(questionId)) {
            return;
        }
        String feedbackId = LLMCallback.concatFeedbackId(messageRound, questionId);
        redisService.set(RedisConstants.FEEDBACK_ID_BO_ID + feedbackId, boId, 1L, TimeUnit.HOURS);
    }
}
