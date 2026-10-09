package com.fip.chatbot.conversation.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.fip.chatbot.common.constants.RedisConstants;
import com.fip.chatbot.common.redis.RedisCache;
import com.fip.chatbot.common.utils.StringUtils;
import com.fip.chatbot.common.utils.uuid.IdUtils;
import com.fip.chatbot.common.utils.uuid.UUID;
import com.fip.chatbot.conversation.dao.ChatMessageConversationDao;
import com.fip.chatbot.conversation.dao.ChatMessageConversationGroupDao;
import com.fip.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.fip.chatbot.conversation.dao.ChatMessageTokenDao;
import com.fip.chatbot.conversation.domain.ChatMessageConversation;
import com.fip.chatbot.conversation.domain.ChatMessageConversationGroup;
import com.fip.chatbot.conversation.domain.ChatMessageHistory;
import com.fip.chatbot.conversation.domain.ChatMessageToken;
import com.fip.chatbot.conversation.domain.TitleGenerateTask;
import com.fip.chatbot.conversation.service.ChatMessageService;
import com.fip.chatbot.schedule.event.StructuredTaskReplyEvent;
import com.fip.chatbot.conversation.service.ConversationTitleAsyncService;
import com.fip.chatbot.conversation.service.TokenUsageRecorder;
import com.fip.chatbot.conversation.support.ConversationOrgAttrsSupport;
import com.fip.chatbot.engram.service.EngramMemoryOrchestrator;
import com.fip.chatbot.digital.domain.DigitalHuman;
import com.fip.chatbot.digital.service.DigitalHumanService;
import com.fip.chatbot.llm.enums.CallbackType;
import com.fip.chatbot.llm.enums.ContentType;
import com.fip.chatbot.rasa.vo.WebhookVo;
import com.fip.chatbot.schedule.dao.ScheduleTaskDefDao;
import com.fip.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.fip.chatbot.schedule.domain.ScheduleTaskDef;
import com.fip.chatbot.schedule.domain.ScheduleTaskInstance;
import com.fip.chatbot.sensitiveWord.service.SensitiveWordService;
import com.fip.chatbot.znt.service.ZntService;
import com.fip.common.constants.Constants;
import com.fip.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class ChatMessageServiceImpl implements ChatMessageService {

    @Resource
    private ApplicationEventPublisher applicationEventPublisher;
    /**
     * 默认分组上限
     */
    private static final int DEFAULT_GROUP_MAX_COUNT = 10;
    /**
     * 分组 / 未分组 / 组内会话列表缓存 TTL（天），与版本号 key 过期一致
     */
    private static final long GROUP_LIST_CACHE_TTL_DAYS = 15L;
    /**
     * Apollo 配置：chatbot.conversation.group.max.count（最小兜底为默认值）
     */
    private static final int maxGroupCount = Math.max(
            ConfigService.getAppConfig().getIntProperty("chatbot.conversation.group.max.count", DEFAULT_GROUP_MAX_COUNT),
            DEFAULT_GROUP_MAX_COUNT
    );

    @Resource
    private ChatMessageHistoryDao chatMessageHistoryDao;
    @Resource
    private ChatMessageTokenDao chatMessageTokenDao;
    @Resource
    private TokenUsageRecorder tokenUsageRecorder;
    @Resource
    private ChatMessageConversationDao chatMessageConversationDao;
    @Resource
    private ChatMessageConversationGroupDao chatMessageConversationGroupDao;
    @Resource
    private DigitalHumanService digitalHumanService;
    @Resource
    private RedisCache redisCache;
    @Resource
    private EngramMemoryOrchestrator engramMemoryOrchestrator;
    @Resource
    private ZntService zntService;
    @Resource
    private SensitiveWordService sensitiveWordService;
    @Resource
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Resource
    private ScheduleTaskDefDao scheduleTaskDefDao;
    @Resource
    private ConversationTitleAsyncService conversationTitleAsyncService;

    /** params：门户创建时携带的标题种子（可长于 provisional） */
    private static final String PARAM_TITLE_SEED = "titleSeed";
    /** params：已知敏感等场景跳过标题 LLM */
    private static final String PARAM_SKIP_TITLE_LLM = "skipTitleLlm";
    private static final int TITLE_MAX_LEN = 100;

    /**
     * 1 保存聊天消息（同步）
     *
     * @param chatMessageHistory 聊天消息
     */
    @Override
    public void saveChatMessageHistory(ChatMessageHistory chatMessageHistory) {
        if (chatMessageHistory == null) {
            return;
        }
        String questionId = chatMessageHistory.getQuestionId();
        if (StringUtils.isNotEmpty(questionId)) {
            ChatMessageHistory existing = chatMessageHistoryDao.selectBYQuestionId(questionId);
            if (existing != null) {
                cacheQuestionHistoryId(questionId, existing.getId());
                log.warn("[chat-history] questionId 已存在，跳过重复入库 questionId={}, existId={}, conversationId={}",
                        questionId, existing.getId(), existing.getConversationId());
                return;
            }
            String lockKey = RedisConstants.getChatChannelQuestionSaveLockKey(questionId);
            boolean locked = redisCache.setCacheObjectIfAbsent(lockKey, "1", 30L, TimeUnit.SECONDS);
            if (!locked) {
                existing = chatMessageHistoryDao.selectBYQuestionId(questionId);
                if (existing != null) {
                    cacheQuestionHistoryId(questionId, existing.getId());
                    log.warn("[chat-history] questionId 并发入库已存在，跳过重复入库 questionId={}, existId={}",
                            questionId, existing.getId());
                    return;
                }
            }
            try {
                existing = chatMessageHistoryDao.selectBYQuestionId(questionId);
                if (existing != null) {
                    cacheQuestionHistoryId(questionId, existing.getId());
                    log.warn("[chat-history] questionId 持锁后已存在，跳过重复入库 questionId={}, existId={}",
                            questionId, existing.getId());
                    return;
                }
                insertChatMessageHistory(chatMessageHistory);
            } finally {
                if (locked) {
                    redisCache.deleteObject(lockKey);
                }
            }
            return;
        }
        insertChatMessageHistory(chatMessageHistory);
    }

    /**
     * 1 保存聊天消息（异步）
     *
     * @param chatMessageHistory 聊天消息
     */
    @Async("asyncServiceExecutor")
    @Override
    public void asyncSaveChatMessageHistory(ChatMessageHistory chatMessageHistory) {
        saveChatMessageHistory(chatMessageHistory);
    }

    private void insertChatMessageHistory(ChatMessageHistory chatMessageHistory) {
        int num = chatMessageHistoryDao.insertSelective(chatMessageHistory);
        if (num > 0) {
            cacheQuestionHistoryId(chatMessageHistory.getQuestionId(), chatMessageHistory.getId());
            updateConversationStatsAfterQuestion(chatMessageHistory.getConversationId());
        } else {
            log.info("保存聊天消息失败,{}", chatMessageHistory);
        }
    }

    private void cacheQuestionHistoryId(String questionId, Long historyId) {
        if (StringUtils.isEmpty(questionId) || historyId == null) {
            return;
        }
        redisCache.setCacheObject(RedisConstants.getChatChannelQuestionKey(questionId), historyId, 10L, TimeUnit.MINUTES);
    }

    private ChatMessageHistory resolveHistoryForReplyUpdate(String questionId) {
        if (StringUtils.isEmpty(questionId)) {
            return null;
        }
        Long cachedId = redisCache.getCacheObject(RedisConstants.getChatChannelQuestionKey(questionId));
        if (cachedId != null) {
            ChatMessageHistory byId = chatMessageHistoryDao.selectByPrimaryKey(cachedId);
            if (byId != null) {
                return byId;
            }
            log.warn("[chat-history] redis 缓存 historyId={} 无效，回退 questionId 查询 questionId={}", cachedId, questionId);
        }
        return chatMessageHistoryDao.selectBYQuestionId(questionId);
    }

    private ChatMessageHistory resolveHistoryForReplyUpdateWithRetry(String questionId) {
        ChatMessageHistory exist = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            exist = resolveHistoryForReplyUpdate(questionId);
            if (exist != null) {
                return exist;
            }
            if (attempt < 3) {
                try {
                    Thread.sleep(200L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        return null;
    }

    /**
     * 2 修改聊天消息
     *
     * @param chatMessageHistory 聊天消息
     */
    @Async("asyncServiceExecutor")
    @Override
    public void asyncUpdateReplyToChatMessageHistory(ChatMessageHistory chatMessageHistory) {
        int num = chatMessageHistoryDao.updateByPrimaryKeySelective(chatMessageHistory);
        if (num > 0) {
            redisCache.deleteObject(RedisConstants.getChatChannelQuestionKey(chatMessageHistory.getQuestionId()));
//            log.info("保存聊天消息成功,{}",chatMessageHistory);
        } else {
            log.info("保存聊天消息失败,{}", chatMessageHistory);
        }
    }

    /**
     * 3 修改聊天消息
     *
     * @param webhookVo 参数
     * @param reply     消息
     */
    @Async("asyncServiceExecutor")
    @Override
    public void asyncUpdateReplyToChatMessageHistory(WebhookVo webhookVo, String reply, String contentType, HashMap<String, Long> tokens, JSONObject extraParams) {
        log.info("保存聊天消息,参数questionId={},tokens={},repley={}", webhookVo.getQuestionId(), tokens);
        ChatMessageHistory exist = resolveHistoryForReplyUpdateWithRetry(webhookVo.getQuestionId());
        if (null == exist) {
            log.warn("[chat-history] 回复落库失败，未找到问题记录 questionId={}, conversationId={}",
                    webhookVo.getQuestionId(), webhookVo.getConversationId());
            return;
        }
        JSONArray content = JSONArray.parse(exist.getContent());

        // 3、查找匹配的assistant回复项
        JSONObject targetAssistantItem = null;
        int targetAssistantIndex = -1;
        if (null != extraParams && extraParams.containsKey("id")) {
            String replyId = extraParams.getString("id");
            for (int i = content.size() - 1; i >= 0; i--) {
                JSONObject item = content.getJSONObject(i);
                if (null != item && "assistant".equals(item.getString("role"))) {
                    String itemId = item.getString("id");
                    if (null != replyId && replyId.equals(itemId)) {
                        targetAssistantItem = item;
                        targetAssistantIndex = i;
                        log.debug("[异步任务入库] 通过roundId匹配到回复: questionId={}, id={}, index={}", webhookVo.getQuestionId(), exist.getId(), i);
                        break;
                    }
                }
            }
        }
        if (null == targetAssistantItem) {
            targetAssistantItem = new JSONObject();
            //{
            //                    "role": "assistant",
            //                    "code": "c2adafbbe8e14701b2dcfc732d1d8b80_0",
            //                    "type": "text",
            //                    "content": "这个错误信息表明你的应用程序在尝试连接到 Eureka 服务注册中心时遇到了问题。具体来说，当应用程序尝试访问 `http://localhost:8761/eureka/` 时，它无法建立连接，因为请求被拒绝了（`Connection refused`）。\n\n`Connection refused` 通常意味着目标服务没有在预期的地址和端口上运行，或者防火墙阻止了连接。以下是一些可能的原因及解决方法：\n\n1. **检查 Eureka 服务器是否正在运行**：\n   - 确保 Eureka Server 应用程序正在运行，并且可以在 `localhost:8761` 上访问。\n   - 尝试通过浏览器或其他工具访问 `http://localhost:8761/` 来确认Eureka Server是否可用。\n\n2. **确认正确的主机名和端口**：\n   - 检查你的配置文件（如 `application.properties` 或 `application.yml`），确保 `eureka.client.serviceUrl.defaultZone` 属性指向了正确的 Eureka 服务地址。\n   - 如果 Eureka 服务运行在不同的主机或容器中，请使用正确的 IP 地址或主机名，而不是 `localhost`。\n\n3. **网络问题**：\n   - 如果 Eureka 服务运行在另一个网络环境中，请检查网络设置，确保客户端可以与服务器通信。\n   - 检查是否有任何防火墙或安全组规则阻止了从客户端到 Eureka 服务器的连接。\n\n4. **依赖项版本冲突**：\n   - 确保所有相关依赖项都是兼容的，并且版本正确。例如，如果使用的是 Spring Cloud 的某个特定版本，确保所有的依赖项都符合该版本的要求。\n\n5. **日志级别调整**：\n   - 调整日志级别以获取更多详细信息，这可能会帮助你诊断问题所在。\n\n如果你已经确认 Eureka 服务正在运行，并且配置正确，但是仍然遇到这个问题，那么可能是由于网络隔离或其他更深层次的问题。在这种情况下，你可能需要进一步调查网络配置或联系系统管理员来协助解决问题。",
            //                    "status": "finished"
            //}
            targetAssistantItem.put("role", "assistant");
            targetAssistantItem.put("content", reply);
            targetAssistantItem.put("code", webhookVo.getCode());
            targetAssistantItem.put("type", contentType);
            // 保存id，用于异步任务归属匹配（支持多回复场景）
            if (null != extraParams && StringUtils.isNotEmpty(extraParams.getString("id"))) {
                targetAssistantItem.put("id", extraParams.getString("id"));
            } else {
                targetAssistantItem.put("id", webhookVo.getQuestionId() + "_1");
            }
        } else {
            targetAssistantItem.put("content", reply);
            targetAssistantItem.put("type", contentType);
        }


        //caption list
        JSONArray captions = redisCache.getCacheObject((RedisConstants.getCaptionListKey(webhookVo.getQuestionId())));
        if (null != captions) {
            targetAssistantItem.put("caption", captions);
        }

        //caption_search list
        JSONArray captionSearch = redisCache.getCacheObject((RedisConstants.getCaptionSearchListKey(webhookVo.getQuestionId())));
        if (null != captionSearch) {
            targetAssistantItem.put("captionSearch", captionSearch);
            targetAssistantItem.put("contentSearch", String.format("搜索到%d篇资料供参考", captionSearch.size()));
        }
        /**
         *    extraParams.put("reply", completeReply.get());
         *                             extraParams.put("contentSearch", captionSearchAtomic.get());
         *                             extraParams.put("plugin", plugin.get());
         *                             extraParams.put("caption", caption.get());
         *                             extraParams.put("id", replyId.get());
         *                             extraParams.put("tools", tools.get());
         */
        if (null != extraParams) {
            //plugin
            if (extraParams.containsKey("plugin")) {
                targetAssistantItem.put("plugin", extraParams.get("plugin"));
            }
            // tools
            if (extraParams.containsKey("tools")) {
                targetAssistantItem.put("tools", extraParams.get("tools"));
            }
            // reasoning
            if (extraParams.containsKey("reasoning")) {
                String reasoning = extraParams.getString("reasoning");
                if (StringUtils.isNotEmpty(reasoning)) {
                    targetAssistantItem.put("reasoning", reasoning);
                }
            }
            mergeFastChannelHistoryExtras(targetAssistantItem, extraParams);
        }
        // 放入会话历史
        if (targetAssistantIndex == -1) {
            content.add(targetAssistantItem);
        } else {
            content.set(targetAssistantIndex, targetAssistantItem);
        }

        exist.setContent(content.toJSONString());
        // 更新新字段：标记包含数字人回复
        exist.setIsRead(true);
        exist.setHasHumanResponse(true);
        exist.setMessageCount(content.size());
        exist.setLastMessageType("human");
        // 更新会话统计信息
        updateConversationStatsAfterReply(exist.getConversationId());
        tokenUsageRecorder.flushPending(webhookVo, exist);
        long tokenTotal;
        if (null != tokens && !tokens.isEmpty()) {
            tokenTotal = tokenUsageRecorder.saveLegacyIfAbsent(webhookVo, exist, tokens);
        } else {
            tokenTotal = tokenUsageRecorder.sumTokenNumByQuestionId(exist.getQuestionId());
        }
        exist.setTokenNum((int) Math.min(tokenTotal, Integer.MAX_VALUE));
        int num = chatMessageHistoryDao.updateByPrimaryKeySelective(exist);
        if (num > 0) {
            // 补充tokens
            redisCache.deleteObject(RedisConstants.getChatChannelQuestionKey(exist.getQuestionId()));
            engramMemoryOrchestrator.completeTurn(webhookVo, reply);
            if (StringUtils.isNotBlank(webhookVo.getTaskRunId())) {
                applicationEventPublisher.publishEvent(new StructuredTaskReplyEvent(
                        webhookVo.getTaskRunId(), webhookVo.getTaskTenantId(), webhookVo.getConversationId(),
                        webhookVo.getQuestionId(), reply, contentType, exist.getContent(), extraParams));
            }
        } else {
            log.info("修改聊天消息失败,{}", exist);
        }
    }

    private static void mergeFastChannelHistoryExtras(JSONObject targetAssistantItem, JSONObject extraParams) {
        if (targetAssistantItem == null || extraParams == null) {
            return;
        }
        putIfPresent(extraParams, targetAssistantItem, "injected");
        putIfPresent(extraParams, targetAssistantItem, "citations");
        putIfPresent(extraParams, targetAssistantItem, "followups");
        putIfPresent(extraParams, targetAssistantItem, "trust");
        putIfPresent(extraParams, targetAssistantItem, "options");
        putIfPresent(extraParams, targetAssistantItem, "brain_conversation_id");
    }

    private static void putIfPresent(JSONObject source, JSONObject target, String key) {
        if (!source.containsKey(key)) {
            return;
        }
        Object value = source.get(key);
        if (value == null) {
            return;
        }
        if (value instanceof String stringValue && StringUtils.isEmpty(stringValue)) {
            return;
        }
        if (value instanceof JSONArray jsonArray && jsonArray.isEmpty()) {
            return;
        }
        if (value instanceof JSONObject jsonObject && jsonObject.isEmpty()) {
            return;
        }
        target.put(key, value);
    }

    /**
     * 更新聊天记录中的异步任务数据
     * 将异步任务数据保存到对应questionId的聊天记录content内指定数字人回复数据内
     * <p>
     * 匹配逻辑（按优先级）：
     * 1. 如果提供了roundId，通过roundId精确匹配对应的assistant回复
     * 2. 如果未提供roundId或匹配失败，使用最后一个assistant回复（最新的）
     * 3. 如果没有找到任何assistant回复，记录警告日志
     *
     * @param callbackType  事件类型
     * @param questionId    问题ID
     * @param id            回复ID（用于匹配对应的assistant回复，如果为null则使用最新的）
     * @param asyncTaskList 异步任务列表
     */
//    @Async("asyncServiceExecutor")
    @Override
    public void updateAsyncTaskToChatMessageHistory(CallbackType callbackType, String questionId, String id, JSONArray asyncTaskList) {
        if (StringUtils.isEmpty(questionId) || null == asyncTaskList || asyncTaskList.isEmpty()) {
            log.warn("[异步任务入库] 参数异常: questionId={}, 回复id={}, asyncTaskList为空", questionId, id);
            return;
        }

        try {
            // 1、根据questionId查询聊天记录
            ChatMessageHistory exist = chatMessageHistoryDao.selectBYQuestionId(questionId);
            if (null == exist) {
                log.warn("[异步任务入库] 未找到聊天记录: questionId={}", questionId);
                return;
            }

            // 2、解析content字段（JSONArray格式）
            JSONArray content;
            try {
                String contentStr = exist.getContent();
                if (StringUtils.isEmpty(contentStr)) {
                    log.warn("[异步任务入库] content为空: questionId={}", questionId);
                    return;
                }
                content = JSONArray.parseArray(contentStr);
                if (null == content || content.isEmpty()) {
                    log.warn("[异步任务入库] content解析后为空: questionId={}", questionId);
                    return;
                }
            } catch (RuntimeException e) {
                log.error("[异步任务入库] content解析失败: questionId={}, error={}", questionId, e.getMessage(), e);
                return;
            }
            //只有问题时
            if (content.size() == 1) {
                JSONObject contentItem = new JSONObject();
                //{
                //                    "role": "assistant",
                //                    "code": "c2adafbbe8e14701b2dcfc732d1d8b80_0",
                //                    "type": "text",
                //                    "content": "这个错误信息表明你的应用程序在尝试连接到 Eureka 服务注册中心时遇到了问题。具体来说，当应用程序尝试访问 `http://localhost:8761/eureka/` 时，它无法建立连接，因为请求被拒绝了（`Connection refused`）。\n\n`Connection refused` 通常意味着目标服务没有在预期的地址和端口上运行，或者防火墙阻止了连接。以下是一些可能的原因及解决方法：\n\n1. **检查 Eureka 服务器是否正在运行**：\n   - 确保 Eureka Server 应用程序正在运行，并且可以在 `localhost:8761` 上访问。\n   - 尝试通过浏览器或其他工具访问 `http://localhost:8761/` 来确认Eureka Server是否可用。\n\n2. **确认正确的主机名和端口**：\n   - 检查你的配置文件（如 `application.properties` 或 `application.yml`），确保 `eureka.client.serviceUrl.defaultZone` 属性指向了正确的 Eureka 服务地址。\n   - 如果 Eureka 服务运行在不同的主机或容器中，请使用正确的 IP 地址或主机名，而不是 `localhost`。\n\n3. **网络问题**：\n   - 如果 Eureka 服务运行在另一个网络环境中，请检查网络设置，确保客户端可以与服务器通信。\n   - 检查是否有任何防火墙或安全组规则阻止了从客户端到 Eureka 服务器的连接。\n\n4. **依赖项版本冲突**：\n   - 确保所有相关依赖项都是兼容的，并且版本正确。例如，如果使用的是 Spring Cloud 的某个特定版本，确保所有的依赖项都符合该版本的要求。\n\n5. **日志级别调整**：\n   - 调整日志级别以获取更多详细信息，这可能会帮助你诊断问题所在。\n\n如果你已经确认 Eureka 服务正在运行，并且配置正确，但是仍然遇到这个问题，那么可能是由于网络隔离或其他更深层次的问题。在这种情况下，你可能需要进一步调查网络配置或联系系统管理员来协助解决问题。",
                //                    "status": "finished"
                //}
                contentItem.put("role", "assistant");
                // 保存id，用于异步任务归属匹配（支持多回复场景）
                if (!id.equals("-1")) {
                    contentItem.put("id", id);
                }
                contentItem.put("asyncTask", asyncTaskList);
                content.add(contentItem);
                // 5、更新数据库
                exist.setContent(content.toJSONString());
                int num = chatMessageHistoryDao.updateByPrimaryKeySelective(exist);
                if (num > 0) {
                    log.info("[异步任务入库成功] questionId={}, id={},  totalTasks={}",
                            questionId, id, asyncTaskList.size());
                } else {
                    log.warn("[异步任务入库失败] questionId={}, 数据库更新返回0", questionId);
                }
                return;
            }

            // 3、查找匹配的assistant回复项
            JSONObject targetAssistantItem = null;
            int targetAssistantIndex = -1;

            // 3.1 优先通过id精确匹配（支持多回复场景）
            if (StringUtils.isNotEmpty(id)) {
                for (int i = content.size() - 1; i >= 0; i--) {
                    JSONObject item = content.getJSONObject(i);
                    if (null != item && "assistant".equals(item.getString("role"))) {
                        String itemId = item.getString("id");
                        if (id.equals(itemId)) {
                            targetAssistantItem = item;
                            targetAssistantIndex = i;
                            log.debug("[异步任务入库] 通过roundId匹配到回复: questionId={}, id={}, index={}", questionId, id, i);
                            break;
                        }
                    }
                }
            }

            // 3.2 如果未提供id或匹配失败，使用第一个assistant回复（最早的）
            if (null == targetAssistantItem) {
                for (int i = 0; i < content.size(); i++) {
                    JSONObject item = content.getJSONObject(i);
                    if (null != item && "assistant".equals(item.getString("role"))) {
                        targetAssistantItem = item;
                        targetAssistantIndex = i;
                        if (StringUtils.isNotEmpty(id)) {
                            log.warn("[异步任务入库] roundId匹配失败，使用最新回复: questionId={}, roundId={}, index={}", questionId, id, i);
                        } else {
                            log.debug("[异步任务入库] 使用最新回复（未提供roundId）: questionId={}, index={}", questionId, i);
                        }
                        break;
                    }
                }
            }

            // 4、如果找到匹配的assistant项，更新或添加asyncTask字段
            if (null != targetAssistantItem) {
                // 获取现有的asyncTask（如果存在），合并新任务
                JSONArray existingAsyncTask = targetAssistantItem.getJSONArray("asyncTask");
                if (null == existingAsyncTask) {
                    existingAsyncTask = new JSONArray();
                }

                // 合并逻辑：根据任务的code去重，保留最新的任务状态
                for (int i = 0; i < asyncTaskList.size(); i++) {
                    JSONObject newTask = asyncTaskList.getJSONObject(i);
                    String newTaskCode = newTask.getString("code");

                    // 查找是否已存在相同code的任务
                    boolean found = false;
                    for (int j = 0; j < existingAsyncTask.size(); j++) {
                        JSONObject existingTask = existingAsyncTask.getJSONObject(j);
                        if (newTaskCode.equals(existingTask.getString("code"))) {
                            // 如果已存在，替换为新任务（保留最新状态）
                            existingAsyncTask.set(j, newTask);
                            found = true;
                            break;
                        }
                    }

                    // 如果不存在，添加新任务
                    if (!found) {
                        existingAsyncTask.add(newTask);
                    }
                }

                // 更新asyncTask字段
                targetAssistantItem.put("asyncTask", existingAsyncTask);
                // 更新content数组
                content.set(targetAssistantIndex, targetAssistantItem);

                // 5、更新数据库
                exist.setContent(content.toJSONString());
                // 更新新字段：标记包含数字人回复
                if (callbackType.equals(CallbackType.ASYNC_REPLY)) {
                    exist.setIsRead(false);
                }
                exist.setHasHumanResponse(true);
                exist.setMessageCount(content.size());
                exist.setLastMessageType("human");
                int num = chatMessageHistoryDao.updateByPrimaryKeySelective(exist);
                // 更新会话统计信息
                if (callbackType.equals(CallbackType.ASYNC_REPLY)) {
                    updateConversationStatsAfterAsyncReply(exist.getConversationId());
                }
                if (num > 0) {
                    log.info("[异步任务入库成功] questionId={}, roundId={}, asyncTaskCount={}, totalTasks={}",
                            questionId, id, asyncTaskList.size(), existingAsyncTask.size());
                } else {
                    log.warn("[异步任务入库失败] questionId={}, 数据库更新返回0", questionId);
                }
            } else {
                log.warn("[异步任务入库] 未找到匹配的assistant回复项: questionId={}, roundId={}, contentSize={}",
                        questionId, id, content.size());
            }
        } catch (RuntimeException e) {
            log.error("[异步任务入库异常] questionId={}, roundId={}, error={}", questionId, id, e.getMessage(), e);
        }
    }

    /**
     * 更新会话的已读状态（拉取聊天记录时调用，使用已有的消息列表）
     *
     * @param conversation 会话对象
     * @param messageList  消息列表（可选，如果提供则从列表中查找最后问题，否则查询数据库）
     */
    private void updateReadStatusForConversation(ChatMessageConversation conversation, List<ChatMessageHistory> messageList) {
        Date now = new Date();
        String lastReadQuestionId = conversation.getLastReadQuestionId();
        boolean isFirstRead = lastReadQuestionId == null || lastReadQuestionId.isEmpty();

        // 检查是否有未读记录（通过数据库查询，性能更好）
        int unreadCount = chatMessageHistoryDao.countUnreadHumanMessages(conversation.getConversationId());
        boolean hasUnread = unreadCount > 0;

        // 如果lastReadQuestionId为空串，代表是第一次更新会话已读状态
        if (isFirstRead) {
            // 批量更新所有未读记录为已读及记录已读时间（一次提交）
            if (hasUnread) {
                chatMessageHistoryDao.batchUpdateUnreadToRead(conversation.getConversationId(), now);
            }
            // 获取最后一个问题的questionId
            String lastQuestionId = getLastQuestionId(conversation.getConversationId(), messageList);
            // 清空会话未读数，更新lastReadQuestionId为最后一个问题的questionId
            conversation.setUnreadCount(0);
            conversation.setLastReadQuestionId(lastQuestionId);
            conversation.setLastReadTime(now);
            chatMessageConversationDao.updateByPrimaryKeySelective(conversation);
        } else {
            if (hasUnread) {
                // 判断有没有未读，批量更新所有未读记录为已读及记录已读时间（一次提交）
                chatMessageHistoryDao.batchUpdateUnreadToRead(conversation.getConversationId(), now);
            }
            if (conversation.getUnreadCount() > 0) {
                // 获取最后一个问题的questionId
                String lastQuestionId = getLastQuestionId(conversation.getConversationId(), messageList);
                // 会话数据变更：清空会话未读数，更新lastReadQuestionId为最后一个问题的questionId
                conversation.setUnreadCount(0);
                conversation.setLastReadQuestionId(lastQuestionId);
                conversation.setLastReadTime(now);
                chatMessageConversationDao.updateByPrimaryKeySelective(conversation);
            }
        }
    }

    /**
     * 更新会话的已读状态（优化版本，只处理未读记录，不查询所有消息）
     *
     * @param conversation 会话对象（必须包含id字段）
     */
    private void updateReadStatusForConversation(ChatMessageConversation conversation) {
        // 检查conversation对象是否有id，如果没有id则无法更新
        if (conversation.getId() == null) {
            log.warn("[更新会话已读状态] conversation对象缺少id字段，无法更新: conversationId={}",
                    conversation.getConversationId());
            return;
        }

        Date now = new Date();
        String lastReadQuestionId = conversation.getLastReadQuestionId();
        boolean isFirstRead = lastReadQuestionId == null || lastReadQuestionId.isEmpty();

        // 检查是否有未读记录（通过数据库查询，性能更好）
        int unreadCount = chatMessageHistoryDao.countUnreadHumanMessages(conversation.getConversationId());
        boolean hasUnread = unreadCount > 0;

        // 检查会话表的unreadCount是否需要更新（即使没有未读记录，如果会话表unreadCount>0，也要清空）
        boolean needUpdateConversation = isFirstRead || hasUnread || conversation.getUnreadCount() != null && conversation.getUnreadCount() > 0;

        if (needUpdateConversation) {
            // 如果有未读记录，批量更新所有未读记录为已读及记录已读时间（一次提交）
            if (hasUnread) {
                int updatedRows = chatMessageHistoryDao.batchUpdateUnreadToRead(conversation.getConversationId(), now);
                log.info("[更新会话已读状态] 批量更新未读记录为已读: conversationId={}, updatedRows={}",
                        conversation.getConversationId(), updatedRows);
            }

            // 查询最后一个问题的questionId（只查询一条记录）
            String lastQuestionId = getLastQuestionId(conversation.getConversationId(), null);

            // 更新会话状态：清空会话未读数，更新lastReadQuestionId和lastReadTime
            conversation.setUnreadCount(0);
            conversation.setLastReadQuestionId(lastQuestionId);
            conversation.setLastReadTime(now);

            // 执行数据库更新
            int updateResult = chatMessageConversationDao.updateByPrimaryKeySelective(conversation);
            if (updateResult > 0) {
                log.info("[更新会话已读状态] 成功更新会话状态: conversationId={}, lastReadQuestionId={}, unreadCount={}",
                        conversation.getConversationId(), lastQuestionId, 0);
            } else {
                log.warn("[更新会话已读状态] 更新会话状态失败，返回0: conversationId={}, id={}",
                        conversation.getConversationId(), conversation.getId());
            }
        } else {
            log.debug("[更新会话已读状态] 无需更新: conversationId={}, isFirstRead={}, hasUnread={}, unreadCount={}",
                    conversation.getConversationId(), isFirstRead, hasUnread, conversation.getUnreadCount());
        }
    }

    /**
     * 获取会话中最后一个问题的questionId
     *
     * @param conversationId 会话ID
     * @param messageList    消息列表（可选，如果提供则从列表中查找，否则查询数据库）
     * @return 最后一个问题的questionId
     */
    private String getLastQuestionId(String conversationId, List<ChatMessageHistory> messageList) {
        // 如果提供了消息列表，从列表中查找
        if (messageList != null && !messageList.isEmpty()) {
            return findLastQuestionId(messageList);
        }
        // 否则从数据库查询最后一条记录（只查询一条，性能更好）
        ChatMessageHistory lastMessage = chatMessageHistoryDao.selectLastByConversationId(conversationId);
        return lastMessage != null && lastMessage.getQuestionId() != null ? lastMessage.getQuestionId() : "";
    }

    /**
     * 找到消息列表中最后一个问题的questionId（根据position，position越大越新）
     *
     * @param messageList 消息列表
     * @return 最后一个问题的questionId
     */
    private String findLastQuestionId(List<ChatMessageHistory> messageList) {
        if (messageList == null || messageList.isEmpty()) {
            return "";
        }
        // 根据position找到最新的记录（position越大越新）
        ChatMessageHistory lastMessage = null;
        int maxPosition = -1;
        for (ChatMessageHistory history : messageList) {
            if (history.getPosition() != null && history.getPosition() > maxPosition) {
                maxPosition = history.getPosition();
                lastMessage = history;
            }
        }
        return lastMessage != null && lastMessage.getQuestionId() != null ? lastMessage.getQuestionId() : "";
    }

    /**
     * 更新会话统计信息（添加回复后）
     *
     * @param conversationId 会话ID
     */
    @Async("asyncServiceExecutor")
    public void updateConversationStatsAfterReply(String conversationId) {
        ChatMessageConversation conversation = chatMessageConversationDao.selectByConversationId(conversationId);
        if (conversation == null) {
            return;
        }
        // 更新数字人消息数量和最后回复时间
        conversation.setHumanMessageCount(conversation.getHumanMessageCount() + 1);
        conversation.setLastHumanMessageTime(new Date());
        // 更新消息总数
        conversation.setMessageTotal(conversation.getMessageTotal() + 1);
        chatMessageConversationDao.updateByPrimaryKeySelective(conversation);
        invalidateSessionListCachesForConversation(conversation);
    }

    /**
     * 更新会话统计信息（添加异步任务回复后）
     *
     * @param conversationId 会话ID
     */
    @Async("asyncServiceExecutor")
    public void updateConversationStatsAfterAsyncReply(String conversationId) {
        ChatMessageConversation conversation = chatMessageConversationDao.selectByConversationId(conversationId);
        if (conversation == null) {
            return;
        }
        conversation.setUnreadCount(conversation.getUnreadCount() + 1);
        // 更新数字人消息数量和最后回复时间
        conversation.setLastHumanMessageTime(new Date());
        // 更新消息总数
        chatMessageConversationDao.updateByPrimaryKeySelective(conversation);
        invalidateSessionListCachesForConversation(conversation);
    }

    @Override
    @Async("asyncServiceExecutor")
    public void appendAisiclawPushMessage(
            String conversationId,
            Long userId,
            String humanCode,
            Integer roleType,
            Integer systemId,
            String markdownText
    ) {
        if (StringUtils.isEmpty(conversationId) || userId == null || StringUtils.isEmpty(humanCode)) {
            return;
        }
        String text = markdownText == null ? "" : markdownText;
        Date now = new Date();
        String questionId = IdUtils.fastSimpleUUID();

        JSONObject assistant = new JSONObject();
        assistant.put("role", "assistant");
        assistant.put("content", text);
        assistant.put("code", humanCode);
        assistant.put("type", ContentType.MARKDOWN.getCode());
        assistant.put("id", questionId + "_1");
        assistant.put("plugin", "");

        JSONArray content = new JSONArray();
        content.add(assistant);

        ChatMessageHistory history = new ChatMessageHistory();
        history.setConversationId(conversationId);
        history.setQuestionId(questionId);
        history.setUserId(userId);
        history.setHumanCode(humanCode);
        history.setRoleType(roleType != null ? roleType : 0);
        history.setSystemId(systemId != null ? systemId : 1);
        history.setStatus(true);
        history.setCreateTime(now);
        history.setUpdateTime(now);
        history.setPosition(getConversationQuestionCount(conversationId));
        history.setHasHumanResponse(true);
        history.setIsRead(false);
        history.setLastMessageType("human");
        history.setMessageCount(1);
        history.setContent(content.toJSONString());
        history.setParams("{\"source\":\"znt_push_proactive\"}");
        ChatMessageConversation conversation = chatMessageConversationDao.selectByConversationId(conversationId);
        if (conversation != null) {
            ConversationOrgAttrsSupport.applyFromConversation(history, conversation);
        }

        int num = chatMessageHistoryDao.insertSelective(history);
        if (num > 0) {
            redisCache.setCacheObject(RedisConstants.getChatChannelQuestionKey(questionId), history.getId(), 10L, TimeUnit.MINUTES);
            updateConversationStatsAfterPush(conversationId, now);
            log.info("[znt-push] saved session history conversationId={}, questionId={}", conversationId, questionId);
        } else {
            log.warn("[znt-push] failed to save session history conversationId={}", conversationId);
        }
    }

    private void updateConversationStatsAfterPush(String conversationId, Date now) {
        ChatMessageConversation conversation = chatMessageConversationDao.selectByConversationId(conversationId);
        if (conversation == null) {
            return;
        }
        conversation.setUnreadCount(conversation.getUnreadCount() + 1);
        conversation.setHumanMessageCount(conversation.getHumanMessageCount() + 1);
        conversation.setMessageTotal(conversation.getMessageTotal() + 1);
        conversation.setLastHumanMessageTime(now);
        conversation.setUpdateTime(now);
        chatMessageConversationDao.updateByPrimaryKeySelective(conversation);
        invalidateSessionListCachesForConversation(conversation);
    }

    /**
     * 更新会话统计信息（添加问题后）
     *
     * @param conversationId 会话ID
     */
    @Async("asyncServiceExecutor")
    public void updateConversationStatsAfterQuestion(String conversationId) {
        ChatMessageConversation conversation = chatMessageConversationDao.selectByConversationId(conversationId);
        if (conversation == null) {
            return;
        }
        // 更新用户消息数量和最后提问时间
        conversation.setUserMessageCount(conversation.getUserMessageCount() + 1);
        conversation.setLastUserMessageTime(new Date());
        // 更新消息总数
        conversation.setMessageTotal(conversation.getMessageTotal() + 1);
        chatMessageConversationDao.updateByPrimaryKeySelective(conversation);
        invalidateSessionListCachesForConversation(conversation);
    }

    /**
     * 4 保存会话（同步）
     *
     * @param chatMessageConversation 会话
     */
    @Override
    public void saveConversation(ChatMessageConversation chatMessageConversation) {
        ChatMessageConversation exist = chatMessageConversationDao.selectByConversationId(chatMessageConversation.getConversationId());
        // 存在不保存
        if (null != exist) {
            return;
        }
        int num = chatMessageConversationDao.insertSelective(chatMessageConversation);
        if (num > 0) {
            log.info("保存会话成功,{}", chatMessageConversation);
            if (chatMessageConversation.getUserId() != null && chatMessageConversation.getSystemId() != null) {
                bumpUngroupedVer(chatMessageConversation.getUserId(), chatMessageConversation.getSystemId());
            }
            scheduleConversationTitleGenerate(chatMessageConversation);
        } else {
            log.info("保存会话失败,{}", chatMessageConversation);
        }
    }

    @Override
    public void invalidateSessionListCaches(ChatMessageConversation conversation) {
        invalidateSessionListCachesForConversation(conversation);
    }

    /**
     * 4 保存会话（异步）
     *
     * @param chatMessageConversation 会话
     */
    @Async("asyncServiceExecutor")
    @Override
    public void asyncSaveConversation(ChatMessageConversation chatMessageConversation) {
        saveConversation(chatMessageConversation);
    }

    /**
     * 5 获取会话问题数量
     *
     * @param conversationId 会话id
     * @return 问题数量
     */
    @Override
    public int getConversationQuestionCount(String conversationId) {
        Integer position = redisCache.getCacheObject(RedisConstants.getChatChannelConversationCountKey(conversationId));
        if (null == position) {
            position = chatMessageHistoryDao.getConversationQuestionCount(conversationId);
            position += 1;
            redisCache.setCacheObject(RedisConstants.getChatChannelConversationCountKey(conversationId), position, 30L, TimeUnit.DAYS);
        } else {
            position += 1;
            redisCache.setCacheObject(RedisConstants.getChatChannelConversationCountKey(conversationId), position, 30L, TimeUnit.DAYS);
        }
        return position;
    }

    /**
     * ------------------------------------- 前台开始 ------------------------------------
     * 1 前台：会话列表
     *
     * @param chatMessageConversation chatMessageConversation
     * @return 会话列表
     */
    @Override
    public SysResult<?> getPortalChatSessionList(ChatMessageConversation chatMessageConversation) {
        // 1、参数校验
        if (null == chatMessageConversation) {
            return SysResult.fail("参数错误");
        }
        if (null == chatMessageConversation.getHumanCode()) {
            return SysResult.fail("参数错误 humanCode 不能为空");
        }
        if (null == chatMessageConversation.getUserId()) {
            return SysResult.fail("参数错误 userId 不能为空");
        }
        applyExcludeConversationIdList(chatMessageConversation);

        int count = chatMessageConversationDao.getPortalChatSessionListCountTotal(chatMessageConversation);
        List<ChatMessageConversation> list = new ArrayList<>();
        if (count > 0) {
            list = chatMessageConversationDao.getPortalChatSessionList(chatMessageConversation);
        }

        // 2、从数据库查询未读会话ID列表（按会话更新时间倒序排序）
        List<String> unreadList = chatMessageConversationDao.getUnreadConversationIdList(chatMessageConversation);
        int unreadCount = unreadList != null ? unreadList.size() : 0;

        JSONObject res = new JSONObject(4);
        res.put("countTotal", count);
        res.put("list", list);
        res.put("unreadCount", unreadCount);
        res.put("unreadList", unreadList != null ? unreadList : new ArrayList<>());
        return SysResult.success(res);
    }

    private void applyExcludeConversationIdList(ChatMessageConversation chatMessageConversation) {
        if (chatMessageConversation.getExcludeConversationIdList() != null
                && !chatMessageConversation.getExcludeConversationIdList().isEmpty()) {
            chatMessageConversation.getParams().put("excludeConversationIdList",
                    chatMessageConversation.getExcludeConversationIdList());
        }
    }

    @Override
    public SysResult<?> getTaskHistorySessionList(ChatMessageConversation chatMessageConversation) {
        if (chatMessageConversation == null) {
            return SysResult.fail("参数错误");
        }
        if (chatMessageConversation.getUserId() == null) {
            return SysResult.fail("参数错误 userId 不能为空");
        }
        chatMessageConversation.setConversationType(2);
        int count = chatMessageConversationDao.countTaskConversationByUser(chatMessageConversation);
        List<ChatMessageConversation> conversations = count > 0
                ? chatMessageConversationDao.listTaskConversationByUser(chatMessageConversation)
                : List.of();
        List<String> unreadList = chatMessageConversationDao.listUnreadTaskConversationIdsByUser(chatMessageConversation);
        List<JSONObject> list = buildTaskConversationItems(chatMessageConversation.getUserId(), conversations);
        JSONObject res = new JSONObject(4);
        res.put("countTotal", count);
        res.put("list", list);
        res.put("unreadCount", unreadList == null ? 0 : unreadList.size());
        res.put("unreadList", unreadList == null ? List.of() : unreadList);
        return SysResult.success(res);
    }

    private List<JSONObject> buildTaskConversationItems(Long userId, List<ChatMessageConversation> conversations) {
        if (conversations == null || conversations.isEmpty()) {
            return List.of();
        }
        List<String> conversationIds = conversations.stream()
                .map(ChatMessageConversation::getConversationId)
                .filter(Objects::nonNull)
                .toList();
        List<ScheduleTaskInstance> instances = conversationIds.isEmpty()
                ? List.of()
                : scheduleTaskInstanceDao.selectLatestByConversationIdsAndExecutor(conversationIds, userId);
        Map<String, ScheduleTaskInstance> instanceMap = new HashMap<>();
        for (ScheduleTaskInstance instance : instances) {
            if (instance.getResultConversationId() != null && !instanceMap.containsKey(instance.getResultConversationId())) {
                instanceMap.put(instance.getResultConversationId(), instance);
            }
        }
        List<Long> taskDefIds = instances.stream()
                .map(ScheduleTaskInstance::getTaskDefId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, ScheduleTaskDef> defMap = new HashMap<>();
        if (!taskDefIds.isEmpty()) {
            List<ScheduleTaskDef> defs = scheduleTaskDefDao.selectByIds(taskDefIds);
            if (defs != null) {
                for (ScheduleTaskDef def : defs) {
                    if (def.getId() != null) {
                        defMap.put(def.getId(), def);
                    }
                }
            }
        }
        List<JSONObject> items = new ArrayList<>(conversations.size());
        for (ChatMessageConversation conversation : conversations) {
            JSONObject item = new JSONObject();
            item.put("conversationId", conversation.getConversationId());
            item.put("title", conversation.getTitle());
            item.put("conversationType", conversation.getConversationType());
            item.put("unreadCount", conversation.getUnreadCount());
            item.put("createTime", conversation.getCreateTime());
            item.put("updateTime", conversation.getUpdateTime());
            ScheduleTaskInstance instance = instanceMap.get(conversation.getConversationId());
            if (instance != null) {
                item.put("taskInstanceId", instance.getId());
                item.put("traceId", instance.getTraceId());
                item.put("instanceStatus", instance.getStatus());
                item.put("taskDefId", instance.getTaskDefId());
                ScheduleTaskDef def = instance.getTaskDefId() == null ? null : defMap.get(instance.getTaskDefId());
                if (def != null) {
                    item.put("taskName", def.getTaskName());
                    item.put("taskStatus", def.getStatus());
                    item.put("taskDeleted", def.getIsDeleted());
                } else {
                    item.put("taskName", null);
                    item.put("taskStatus", null);
                    item.put("taskDeleted", null);
                }
            } else {
                item.put("taskInstanceId", null);
                item.put("traceId", null);
                item.put("instanceStatus", null);
                item.put("taskDefId", null);
                item.put("taskName", null);
                item.put("taskStatus", null);
                item.put("taskDeleted", null);
            }
            items.add(item);
        }
        return items;
    }

    /**
     * 前台：获取会话详情
     *
     * @param chatMessageConversation 查询条件
     * @return 会话详情
     */
    @Override
    public SysResult<?> getPortalChatSessionDetail(ChatMessageConversation chatMessageConversation) {
        if (chatMessageConversation == null) {
            return SysResult.fail("参数错误");
        }
        if (StringUtils.isEmpty(chatMessageConversation.getConversationId())) {
            return SysResult.fail("参数错误:conversationId不能为空");
        }
        if (chatMessageConversation.getUserId() == null) {
            return SysResult.fail("参数错误:userId不能为空");
        }
        ChatMessageConversation exist = chatMessageConversationDao.selectByConversationId(
                chatMessageConversation.getConversationId());
        if (exist == null) {
            return SysResult.fail("会话不存在");
        }
        if (!Objects.equals(exist.getUserId(), chatMessageConversation.getUserId())) {
            log.info("[查询会话详情] 无权查看会话 [conversationId={}],登录用户[id={}]",
                    chatMessageConversation.getConversationId(), chatMessageConversation.getUserId());
            return SysResult.fail("无权查看会话");
        }
        return SysResult.success(exist);
    }

    /**
     * 前台：会话编辑
     *
     * @param chatMessageConversation chatMessageConversation
     * @return 结果
     */
    @Override
    public SysResult<?> updatePortalChatSession(ChatMessageConversation chatMessageConversation) {
        //1、参数校验
        if (null == chatMessageConversation.getConversationId()) {
            return SysResult.fail("参数错误:conversationId不能为空");
        }
        if (null == chatMessageConversation.getTitle()) {
            return SysResult.fail("参数错误:title不能为空");
        }
        // 截取长度
        if (chatMessageConversation.getTitle().length() > 100) {
            chatMessageConversation.setTitle(chatMessageConversation.getTitle().substring(0, 100));
        }
        ChatMessageConversation exist = chatMessageConversationDao.selectByConversationId(chatMessageConversation.getConversationId());
        if (null == exist) {
            return SysResult.fail("会话不存在");
        }
        if (!exist.getUserId().toString().equals(chatMessageConversation.getParams().get("userId").toString())) {
            log.info("[修改会话] 无权修改会话 [conversationId={}],登录用户[id={}]", chatMessageConversation.getConversationId(), chatMessageConversation.getParams().get("userId"));
            return SysResult.fail("无权修改会话");
        }
        chatMessageConversation.setId(exist.getId());
        int num = chatMessageConversationDao.updateByPrimaryKeySelective(chatMessageConversation);
        if (num >= 0) {
            conversationTitleAsyncService.markTitleManual(chatMessageConversation.getConversationId());
            invalidateSessionListCachesForConversation(exist);
            log.info("[修改会话]成功！[conversationId={}],登录用户[id={}]", chatMessageConversation.getConversationId(), chatMessageConversation.getParams().get("userId"));
            return SysResult.success("修改成功");
        } else {
            return SysResult.fail("修改失败");
        }
    }

    /**
     * 前台：会话删除
     *
     * @param chatMessageConversation chatMessageConversation
     * @return 结果
     */
    @Override
    public SysResult<?> deletePortalChatSession(ChatMessageConversation chatMessageConversation) {
        //1、参数校验
        if (null == chatMessageConversation.getConversationId()) {
            return SysResult.fail("参数错误:conversationId不能为空");
        }
        if (null == chatMessageConversation.getTitle()) {
            return SysResult.fail("参数错误:title不能为空");
        }

        ChatMessageConversation exist = chatMessageConversationDao.selectByConversationId(chatMessageConversation.getConversationId());
        if (null == exist) {
            log.info("[删除会话] 会话不存在 [conversationId={}]", chatMessageConversation.getConversationId());
            return SysResult.fail("删除成功");
        }
        if (!exist.getUserId().toString().equals(chatMessageConversation.getParams().get("userId").toString())) {
            log.info("[删除会话] 无权删除会话 [conversationId={}],登录用户[id={}]", chatMessageConversation.getConversationId(), chatMessageConversation.getParams().get("userId"));
            return SysResult.fail("无权删除会话");
        }
        chatMessageConversation.setId(exist.getId());
        chatMessageConversation.setStatus(false);
        int num = chatMessageConversationDao.updateByPrimaryKeySelective(chatMessageConversation);
        if (num > 0) {
            invalidateSessionListCachesForConversation(exist);
            log.info("[删除会话]成功！[conversationId={}],登录用户[id={}]", chatMessageConversation.getConversationId(), chatMessageConversation.getParams().get("userId"));
            return SysResult.success("删除成功");
        } else {
            log.info("[删除会话]失败！[conversationId={}],登录用户[id={}]", chatMessageConversation.getConversationId(), chatMessageConversation.getParams().get("userId"));
            return SysResult.fail("删除失败");
        }
    }

    /**
     * 前台：批量删除个人会话（逻辑删除 status=0）
     */
    @Override
    public SysResult<?> batchDeletePortalChatSession(ChatMessageConversation chatMessageConversation) {
        if (chatMessageConversation == null || chatMessageConversation.getParams() == null
                || chatMessageConversation.getParams().get("conversationIds") == null) {
            return SysResult.fail("参数错误:conversationIds不能为空");
        }
        Object rawIds = chatMessageConversation.getParams().get("conversationIds");
        if (!(rawIds instanceof List<?> ids) || ids.isEmpty()) {
            return SysResult.fail("参数错误:conversationIds不能为空");
        }
        if (ids.size() > 100) {
            return SysResult.fail("参数错误:单次最多删除100条会话");
        }
        Long userId = Long.parseLong(chatMessageConversation.getParams().get("userId").toString());
        Integer systemId = resolveSystemIdForBatch(chatMessageConversation, null);
        chatMessageConversation.setSystemId(systemId);
        chatMessageConversation.setUserId(userId);
        List<Long> distinctGroupIds = chatMessageConversationDao.selectDistinctGroupIdsByConversationIds(chatMessageConversation);
        int num = chatMessageConversationDao.batchDeleteByConversationIds(chatMessageConversation);
        if (num > 0 && systemId != null) {
            invalidateBatchDeleteCaches(userId, systemId, distinctGroupIds);
        }
        log.info("[批量删除会话] successCount={}, 登录用户[id={}]", num, userId);
        JSONObject res = new JSONObject();
        res.put("successCount", num);
        return SysResult.success(res);
    }

    /**
     * 前台：获取会话消息列表。
     * <p>
     * 分页策略：
     * <ul>
     *   <li>首次加载：仅传 conversationId + pageNum/pageSize，按 id 倒序取一页后在内存中反转为正序展示；</li>
     *   <li>向上翻页：额外传 historyId（当前列表最旧消息的 chat_message_history.id），
     *       列表仅查询 id 小于该游标的更早消息；countTotal 仍为会话消息总条数，不受游标影响。</li>
     * </ul>
     *
     * @param chatMessageConversation 查询条件（conversationId 必填，historyId 可选）
     * @return countTotal + list（list 按 id 正序，便于前端直接渲染）
     */
    @Override
    public SysResult<?> getPortalChatSessionMessageList(ChatMessageConversation chatMessageConversation) {
        SysResult<?> accessError = validatePortalChatSessionMessageAccess(chatMessageConversation);
        if (accessError != null) {
            return accessError;
        }
        ChatMessageConversation exist = chatMessageConversationDao.selectByConversationId(
                chatMessageConversation.getConversationId());
        return SysResult.success(queryChatSessionMessageList(chatMessageConversation, exist, true));
    }

    @Override
    public SysResult<?> getInternalChatSessionMessageList(ChatMessageConversation chatMessageConversation) {
        if (chatMessageConversation == null) {
            return SysResult.fail("参数错误");
        }
        if (chatMessageConversation.getConversationId() == null) {
            return SysResult.fail("参数错误:conversationId不能为空");
        }
        chatMessageConversation.setUserId(null);
        applyEndTimestamp(chatMessageConversation);
        return SysResult.success(queryChatSessionMessageList(chatMessageConversation, null, false));
    }

    private SysResult<?> validatePortalChatSessionMessageAccess(ChatMessageConversation chatMessageConversation) {
        if (null == chatMessageConversation.getConversationId()) {
            return SysResult.fail("参数错误:conversationId不能为空");
        }
        ChatMessageConversation exist = chatMessageConversationDao.selectByConversationId(
                chatMessageConversation.getConversationId());
        if (null == exist) {
            log.info("[会话记录] 会话不存在 [conversationId={}]", chatMessageConversation.getConversationId());
            return SysResult.fail("数据不存在");
        }
        if (chatMessageConversation.getUserId() == null
                || !exist.getUserId().toString().equals(chatMessageConversation.getUserId().toString())) {
            log.info("[会话记录] 无权获取会话记录 [conversationId={}],登录用户[id={}]",
                    chatMessageConversation.getConversationId(), chatMessageConversation.getUserId());
            return SysResult.fail("无权获取会话记录");
        }
        return null;
    }

    private JSONObject queryChatSessionMessageList(ChatMessageConversation chatMessageConversation,
                                                   ChatMessageConversation exist,
                                                   boolean updateReadStatus) {
        int count = chatMessageHistoryDao.getPortalChatSessionMessageListByConversationIdCountTotal(
                chatMessageConversation);
        List<ChatMessageHistory> list = new ArrayList<>();
        if (count > 0) {
            list = chatMessageHistoryDao.getPortalChatSessionMessageListByConversationId(chatMessageConversation);
            list = list.reversed();
            if (updateReadStatus) {
                updateReadStatusForConversation(exist, list);
            }
        }
        JSONObject res = new JSONObject(2);
        res.put("countTotal", count);
        res.put("list", list);
        return res;
    }

    private void applyEndTimestamp(ChatMessageConversation chatMessageConversation) {
        if (chatMessageConversation.getEndTimestamp() != null) {
            chatMessageConversation.getParams().put("endTimestamp", chatMessageConversation.getEndTimestamp());
        }
    }

    /**
     * 前台：获取会话消息详情。
     * @param chatMessageConversation 查询条件
     * @return
     */
    @Override
    public SysResult<?> getPortalChatSessionMessageDetail(ChatMessageConversation chatMessageConversation) {
        if (null == chatMessageConversation.getConversationId()) {
            return SysResult.fail("参数错误:conversationId不能为空");
        }
        // countTotal 维持原逻辑：统计会话下全部消息条数，与 historyId 无关
        int count = chatMessageHistoryDao.getPortalChatSessionMessageListByConversationIdCountTotal(chatMessageConversation);
        List<ChatMessageHistory> list = new ArrayList<>();
        if (count > 0) {
            // SQL 按 id 倒序分页；内存反转后变为 id 正序，与聊天时间线一致
            list = chatMessageHistoryDao.getPortalChatSessionMessageListByConversationId(chatMessageConversation);
            list = list.reversed();
        }
        JSONObject res = new JSONObject(2);
        res.put("countTotal", count);
        res.put("list", list);
        return SysResult.success(res);
    }
    /**
     * 前台：创建会话
     *
     * @param chatMessageConversation chatMessageConversation
     * @return 结果
     */
    @Override
    public SysResult<?> createPortalChatSession(ChatMessageConversation chatMessageConversation) {
        //1、参数校验
        if (null == chatMessageConversation.getHumanCode()) {
            return SysResult.fail("参数错误:humanCode不能为空");
        }
        if (null == chatMessageConversation.getSystemId()) {
            return SysResult.fail("参数错误:SystemId不能为空");
        }
        if (StringUtils.isBlank(chatMessageConversation.getTitle())) {
            return SysResult.fail("参数错误:title不能为空");
        }
        String conversionId = getConversionId();
        chatMessageConversation.setConversationId(conversionId);
        String humanCode = chatMessageConversation.getHumanCode();
        // 保留种子（截断前），供异步标题生成
        String seedContent = chatMessageConversation.getTitle();
        // 敏感词校验
        boolean containsSensitiveWord = sensitiveWordService.containsSensitiveWord(chatMessageConversation, humanCode);
        if (containsSensitiveWord) {
            sensitiveWordService.handleSensitiveWord(chatMessageConversation);
        }
        // 截取长度 → 临时标题
        if (chatMessageConversation.getTitle().length() > TITLE_MAX_LEN) {
            chatMessageConversation.setTitle(chatMessageConversation.getTitle().substring(0, TITLE_MAX_LEN));
        }
        DigitalHuman human = digitalHumanService.getPortalDigitalHumanByCode(humanCode);
        if (null == human) {
            return SysResult.fail("数字人不存在");
        }
        chatMessageConversation.setUserId(Long.parseLong(chatMessageConversation.getParams().get("userId").toString()));
        chatMessageConversation.setRoleType(Integer.parseInt(String.valueOf(human.getRoleType())));
        chatMessageConversation.setConversationId(conversionId);
        chatMessageConversation.setCreateTime(new Date());
        if (containsSensitiveWord) {
            chatMessageConversation.getParams().put(PARAM_SKIP_TITLE_LLM, true);
        } else {
            chatMessageConversation.getParams().put(PARAM_TITLE_SEED, seedContent);
        }
        // 统一走 saveConversation：insert 成功后调度异步标题生成
        saveConversation(chatMessageConversation);
        ChatMessageConversation saved = chatMessageConversationDao.selectByConversationId(conversionId);
        if (saved != null) {
            chatMessageConversation.setId(saved.getId());
            chatMessageConversation.getParams().put("titleGenerating", !containsSensitiveWord);
            chatMessageConversation.getParams().remove(PARAM_TITLE_SEED);
            chatMessageConversation.getParams().remove(PARAM_SKIP_TITLE_LLM);
            log.info("[创建会话]成功！[conversationId={}],登录用户[id={}]", conversionId,
                    chatMessageConversation.getParams().get("userId"));
            return SysResult.success(chatMessageConversation);
        }
        return SysResult.fail("[创建会话]失败");
    }

    /**
     * 前台：获取搜索结果
     *
     * @param questionId 问题id
     * @return 结果
     */
    @Override
    public SysResult<?> getPortalChatHistorySearchResult(String questionId) {
        JSONArray captionSearch = redisCache.getCacheObject((RedisConstants.getCaptionSearchListKey(questionId)));
        if (null != captionSearch) {
            return SysResult.success(captionSearch);
        } else {
            ChatMessageHistory exist = chatMessageHistoryDao.selectBYQuestionId(questionId);
            if (null != exist) {
                JSONArray content = JSONArray.parse(exist.getContent());
                if (content.size() == 2) {
                    captionSearch = content.getJSONObject(1).getJSONArray("captionSearch");
                    if (null != captionSearch) {
                        redisCache.setCacheObject((RedisConstants.getCaptionSearchListKey(questionId)), captionSearch, 30L, TimeUnit.MINUTES);
                        return SysResult.success(captionSearch);
                    }
                }
            }
        }
        return SysResult.success(new JSONArray());
    }

    /**
     * 前台：用户端上报会话已读
     *
     * @param chatMessageConversation 会话信息（需要包含conversationId和userId）
     * @return 结果
     */
    @Override
    public SysResult<?> reportConversationRead(ChatMessageConversation chatMessageConversation) {
        //1、参数校验
        if (null == chatMessageConversation.getConversationId()) {
            return SysResult.fail("参数错误:conversationId不能为空");
        }
        if (null == chatMessageConversation.getUserId()) {
            return SysResult.fail("参数错误:userId不能为空");
        }

        //2、查询会话信息
        ChatMessageConversation exist = chatMessageConversationDao.selectByConversationId(chatMessageConversation.getConversationId());
        //开个异步线程处理调用
        // POST
        //http://10.100.23.30:8082/digitalPeople/clearUnReadNum
        //参数 body {"messageRound":"message-round:$0147693366578316:$376,2172541244122230:$1767505166988"}
        if (chatMessageConversation.getConversationId().startsWith("message-round:")) {
            JSONObject params = new JSONObject(2);
            params.put("messageRound", chatMessageConversation.getConversationId());
            params.put("userId", chatMessageConversation.getUserId());
            zntService.clearUnReadNum(params);
        }

        if (null == exist) {
            log.info("[上报会话已读] 会话不存在 [conversationId={}]", chatMessageConversation.getConversationId());
            return SysResult.fail("会话不存在");
        }

        //3、权限校验
        if (!exist.getUserId().toString().equals(chatMessageConversation.getUserId().toString())) {
            log.info("[上报会话已读] 无权操作会话 [conversationId={}],登录用户[id={}]",
                    chatMessageConversation.getConversationId(), chatMessageConversation.getUserId());
            return SysResult.fail("无权操作该会话");
        }

        //4、更新会话已读状态（优化：只处理未读记录）
        updateReadStatusForConversation(exist);

        log.info("[上报会话已读]成功！[conversationId={}],登录用户[id={}]",
                chatMessageConversation.getConversationId(), chatMessageConversation.getUserId());
        return SysResult.success("上报成功");
    }

    /**
     * 前台：获取消息历史参数
     *
     * @param questionId 问题id
     * @return 结果
     */
    @Override
    public String getMessageHistoryParamsByQuestionId(String questionId) {
        ChatMessageHistory exist = chatMessageHistoryDao.selectBYQuestionId(questionId);
        if (null != exist) {
            return exist.getParams();
        }
        return null;
    }

    @Override
    public SysResult<?> createConversationGroup(ChatMessageConversationGroup group) {
        if (group == null || group.getUserId() == null || group.getSystemId() == null || StringUtils.isEmpty(group.getGroupName())) {
            return SysResult.fail("参数错误");
        }
        if (group.getGroupName().length() > 10) {
            return SysResult.fail("分组名称长度不能超过10个字符");
        }
        // 每个用户、每个系统下分组数量上限（Apollo可配置）
        ChatMessageConversationGroup countQuery = new ChatMessageConversationGroup();
        countQuery.setUserId(group.getUserId());
        countQuery.setSystemId(group.getSystemId());
        int count = chatMessageConversationGroupDao.getGroupListCountTotal(countQuery);
        if (count >= maxGroupCount) {
            return SysResult.fail("个人分组数量已达上限(" + maxGroupCount + ")");
        }
        ChatMessageConversationGroup query = new ChatMessageConversationGroup();
        query.setUserId(group.getUserId());
        query.setSystemId(group.getSystemId());
        query.setGroupName(group.getGroupName());
        ChatMessageConversationGroup exist = chatMessageConversationGroupDao.selectByName(query);
        if (exist != null) {
            return SysResult.fail("分组名称已存在");
        }
        group.setStatus(true);
        group.setIsPinned(0);
        group.setCreateTime(new Date());
        int num = chatMessageConversationGroupDao.insertSelective(group);
        if (num > 0) {
            bumpGroupMetaVer(group.getUserId(), group.getSystemId());
        }
        return num > 0 ? SysResult.success(group) : SysResult.fail("创建分组失败");
    }

    @Override
    public SysResult<?> updateConversationGroup(ChatMessageConversationGroup group) {
        if (group == null || group.getId() == null || group.getUserId() == null) {
            return SysResult.fail("参数错误");
        }
        ChatMessageConversationGroup exist = chatMessageConversationGroupDao.selectByPrimaryKey(group.getId());
        if (exist == null || !Boolean.TRUE.equals(exist.getStatus())) {
            return SysResult.fail("分组不存在");
        }
        if (!Objects.equals(exist.getUserId(), group.getUserId())) {
            return SysResult.fail("无权操作分组");
        }
        if (StringUtils.isNotEmpty(group.getGroupName())) {
            if (group.getGroupName().length() > 10) {
                return SysResult.fail("分组名称长度不能超过10个字符");
            }
            ChatMessageConversationGroup query = new ChatMessageConversationGroup();
            query.setUserId(group.getUserId());
            query.setSystemId(exist.getSystemId());
            query.setGroupName(group.getGroupName());
            ChatMessageConversationGroup dup = chatMessageConversationGroupDao.selectByName(query);
            if (dup != null && !dup.getId().equals(group.getId())) {
                return SysResult.fail("分组名称已存在");
            }
        }
        group.setSystemId(exist.getSystemId());
        int num = chatMessageConversationGroupDao.updateByPrimaryKeySelective(group);
        if (num > 0) {
            bumpGroupMetaVer(group.getUserId(), exist.getSystemId());
        }
        return num > 0 ? SysResult.success("更新成功") : SysResult.fail("更新失败");
    }

    @Override
    public SysResult<?> deleteConversationGroup(ChatMessageConversationGroup group) {
        if (group == null || group.getId() == null || group.getUserId() == null) {
            return SysResult.fail("参数错误");
        }
        ChatMessageConversationGroup exist = chatMessageConversationGroupDao.selectByPrimaryKey(group.getId());
        if (exist == null || !Boolean.TRUE.equals(exist.getStatus())) {
            return SysResult.fail("分组不存在");
        }
        if (!Objects.equals(exist.getUserId(), group.getUserId())) {
            return SysResult.fail("无权操作分组");
        }
        ChatMessageConversationGroup updateGroup = new ChatMessageConversationGroup();
        updateGroup.setId(exist.getId());
        updateGroup.setStatus(false);
        int num = chatMessageConversationGroupDao.updateByPrimaryKeySelective(updateGroup);
        if (num <= 0) {
            return SysResult.fail("删除失败");
        }
        ChatMessageConversation clear = new ChatMessageConversation();
        clear.setUserId(group.getUserId());
        clear.setSystemId(exist.getSystemId());
        clear.setGroupId(exist.getId());
        // 分组删除后，按规则将该分组下会话回收为未分组（group_id=0）
        chatMessageConversationDao.clearGroupIdByGroup(clear);
        bumpGroupMetaVer(group.getUserId(), exist.getSystemId());
        bumpUngroupedVer(group.getUserId(), exist.getSystemId());
        bumpGroupSessionsVer(group.getUserId(), exist.getSystemId(), exist.getId());
        return SysResult.success("删除成功");
    }

    @Override
    public SysResult<?> pinConversationGroup(ChatMessageConversationGroup group) {
        return updateGroupPinStatus(group, 1);
    }

    @Override
    public SysResult<?> unpinConversationGroup(ChatMessageConversationGroup group) {
        return updateGroupPinStatus(group, 0);
    }

    @Override
    public SysResult<?> getConversationGroupList(ChatMessageConversationGroup group) {
        if (group == null || group.getUserId() == null || group.getSystemId() == null) {
            return SysResult.fail("参数错误");
        }
        Long userId = group.getUserId();
        Integer systemId = group.getSystemId();
        long verMeta = getCacheVersion(RedisConstants.getConversationGroupMetaVerKey(userId, systemId));
        String metaKey = RedisConstants.getConversationGroupMetaDataKey(userId, systemId, verMeta);
        JSONObject metaBox = redisCache.getCacheObject(metaKey);
        int count;
        List<ChatMessageConversationGroup> list;
        if (metaBox != null) {
            count = metaBox.getIntValue("countTotal");
            list = JSON.parseArray(metaBox.getString("listJson"), ChatMessageConversationGroup.class);
            if (list == null) {
                list = new ArrayList<>();
            }
        } else {
            count = chatMessageConversationGroupDao.getGroupListCountTotal(group);
            list = count > 0 ? chatMessageConversationGroupDao.getGroupList(group) : new ArrayList<>();
            JSONObject toCache = new JSONObject();
            toCache.put("countTotal", count);
            toCache.put("listJson", JSON.toJSONString(list));
            redisCache.setCacheObject(metaKey, toCache, GROUP_LIST_CACHE_TTL_DAYS, TimeUnit.DAYS);
        }
        List<ChatMessageConversationGroup> out = new ArrayList<>(list.size());
        for (ChatMessageConversationGroup item : list) {
            ChatMessageConversationGroup shell = item;
            long verSess = getCacheVersion(RedisConstants.getConversationGroupSessionsVerKey(userId, systemId, item.getId()));
            String sessKey = RedisConstants.getConversationGroupSessionsDataKey(userId, systemId, item.getId(), verSess);
            List<ChatMessageConversation> sessionList = redisCache.getCacheObject(sessKey);
            if (sessionList == null) {
                ChatMessageConversation query = new ChatMessageConversation();
                query.setUserId(userId);
                query.setSystemId(systemId);
                query.setGroupId(item.getId());
                sessionList = chatMessageConversationDao.getGroupAllSessionList(query);
                redisCache.setCacheObject(sessKey, sessionList, GROUP_LIST_CACHE_TTL_DAYS, TimeUnit.DAYS);
            }
            shell.setSessionList(new ArrayList<>(sessionList));
            out.add(shell);
        }
        JSONObject res = new JSONObject();
        res.put("countTotal", count);
        res.put("list", out);
        return SysResult.success(res);
    }

    @Override
    public SysResult<?> moveSessionToGroup(ChatMessageConversation conversation) {
        if (conversation == null || StringUtils.isEmpty(conversation.getConversationId()) || conversation.getParams() == null) {
            return SysResult.fail("参数错误");
        }
        ChatMessageConversation exist = chatMessageConversationDao.selectByConversationId(conversation.getConversationId());
        if (exist == null) {
            return SysResult.fail("会话不存在");
        }
        Long userId = Long.parseLong(conversation.getParams().get("userId").toString());
        if (!Objects.equals(exist.getUserId(), userId)) {
            return SysResult.fail("无权操作会话");
        }
        Long groupId = conversation.getGroupId() == null ? 0L : conversation.getGroupId();
        if (groupId > 0) {
            ChatMessageConversationGroup group = chatMessageConversationGroupDao.selectByPrimaryKey(groupId);
            if (group == null || !Boolean.TRUE.equals(group.getStatus())) {
                return SysResult.fail("分组不存在");
            }
            if (!Objects.equals(group.getUserId(), userId)) {
                return SysResult.fail("无权操作分组");
            }
            if (!Objects.equals(group.getSystemId(), exist.getSystemId())) {
                return SysResult.fail("分组与会话系统不一致");
            }
        }
        ChatMessageConversation update = new ChatMessageConversation();
        update.setId(exist.getId());
        update.setGroupId(groupId);
        int num = chatMessageConversationDao.updateByPrimaryKeySelective(update);
        if (num > 0) {
            Long oldG = exist.getGroupId() == null ? 0L : exist.getGroupId();
            Long newG = groupId;
            if (!Objects.equals(oldG, newG)) {
                touchSessionCachesForMove(userId, exist.getSystemId(), oldG, newG);
            }
        }
        return num > 0 ? SysResult.success("操作成功") : SysResult.fail("操作失败");
    }

    @Override
    public SysResult<?> batchMoveSessionToGroup(ChatMessageConversation conversation) {
        return batchMoveInternal(conversation, conversation.getGroupId() == null ? 0L : conversation.getGroupId());
    }

    @Override
    public SysResult<?> batchRemoveSessionFromGroup(ChatMessageConversation conversation) {
        return batchMoveInternal(conversation, 0L);
    }

    @Override
    public SysResult<?> pinSession(ChatMessageConversation conversation) {
        return updateSessionPinStatus(conversation, 1);
    }

    @Override
    public SysResult<?> unpinSession(ChatMessageConversation conversation) {
        return updateSessionPinStatus(conversation, 0);
    }

    @Override
    public SysResult<?> getGroupSessionList(ChatMessageConversation conversation) {
        if (conversation == null || conversation.getUserId() == null || conversation.getGroupId() == null) {
            return SysResult.fail("参数错误");
        }
        Long userId = conversation.getUserId();
        Integer systemId = conversation.getSystemId();
        if (systemId != null) {
            long ver = getCacheVersion(RedisConstants.getConversationGroupSessionsVerKey(userId, systemId, conversation.getGroupId()));
            int qHash = sessionListPageQueryHash(conversation);
            String pageKey = RedisConstants.getGroupSessionPageCacheKey(userId, systemId, conversation.getGroupId(), ver, qHash);
            JSONObject cached = redisCache.getCacheObject(pageKey);
            if (cached != null) {
                return SysResult.success(cached);
            }
        }
        int count = chatMessageConversationDao.getGroupSessionListCountTotal(conversation);
        List<ChatMessageConversation> list = count > 0 ? chatMessageConversationDao.getGroupSessionList(conversation) : new ArrayList<>();
        JSONObject res = new JSONObject();
        res.put("countTotal", count);
        res.put("list", list);
        if (systemId != null) {
            long ver = getCacheVersion(RedisConstants.getConversationGroupSessionsVerKey(userId, systemId, conversation.getGroupId()));
            int qHash = sessionListPageQueryHash(conversation);
            String pageKey = RedisConstants.getGroupSessionPageCacheKey(userId, systemId, conversation.getGroupId(), ver, qHash);
            redisCache.setCacheObject(pageKey, res, GROUP_LIST_CACHE_TTL_DAYS, TimeUnit.DAYS);
        }
        return SysResult.success(res);
    }

    @Override
    public SysResult<?> getUngroupedSessionList(ChatMessageConversation conversation) {
        if (conversation == null || conversation.getUserId() == null) {
            return SysResult.fail("参数错误");
        }
        Long userId = conversation.getUserId();
        Integer systemId = conversation.getSystemId();
        if (systemId != null) {
            long ver = getCacheVersion(RedisConstants.getConversationUngroupedVerKey(userId, systemId));
            int qHash = sessionListPageQueryHash(conversation);
            String pageKey = RedisConstants.getUngroupedSessionPageCacheKey(userId, systemId, ver, qHash);
            JSONObject cached = redisCache.getCacheObject(pageKey);
            if (cached != null) {
                return SysResult.success(cached);
            }
        }
        int count = chatMessageConversationDao.getUngroupedSessionListCountTotal(conversation);
        List<ChatMessageConversation> list = count > 0 ? chatMessageConversationDao.getUngroupedSessionList(conversation) : new ArrayList<>();
        JSONObject res = new JSONObject();
        res.put("countTotal", count);
        res.put("list", list);
        if (systemId != null) {
            long ver = getCacheVersion(RedisConstants.getConversationUngroupedVerKey(userId, systemId));
            int qHash = sessionListPageQueryHash(conversation);
            String pageKey = RedisConstants.getUngroupedSessionPageCacheKey(userId, systemId, ver, qHash);
            redisCache.setCacheObject(pageKey, res, GROUP_LIST_CACHE_TTL_DAYS, TimeUnit.DAYS);
        }
        return SysResult.success(res);
    }

    @Override
    public SysResult<?> appendSessionHistory(ChatMessageConversation conversation) {
        if (conversation == null || StringUtils.isEmpty(conversation.getConversationId()) || conversation.getUserId() == null) {
            return SysResult.fail("参数错误");
        }
        ChatMessageConversation existConversation = chatMessageConversationDao.selectByConversationId(conversation.getConversationId());
        if (existConversation == null) {
            return SysResult.fail("会话不存在");
        }
        if (!Objects.equals(existConversation.getUserId(), conversation.getUserId())) {
            return SysResult.fail("无权操作会话");
        }
        if (conversation.getParams() == null) {
            return SysResult.fail("参数错误");
        }
        String appendType = String.valueOf(conversation.getParams().getOrDefault("appendType", "USER"));
        String questionId = String.valueOf(conversation.getParams().getOrDefault("questionId", ""));
        String text = String.valueOf(conversation.getParams().getOrDefault("content", ""));
        if (StringUtils.isEmpty(text)) {
            text = String.valueOf(conversation.getParams().getOrDefault("text", ""));
        }
        if (StringUtils.isEmpty(text)) {
            return SysResult.fail("参数错误:content不能为空");
        }
        String userName = String.valueOf(conversation.getParams().getOrDefault("userName", ""));
        Date now = new Date();
        if (StringUtils.isEmpty(questionId)) {
            if ("ASSISTANT".equalsIgnoreCase(appendType)) {
                // 策略A：assistant 未传 questionId 时，挂到会话最后一条 history
                ChatMessageHistory last = chatMessageHistoryDao.selectLastByConversationId(conversation.getConversationId());
                if (last == null) {
                    questionId = "Q" + UUID.randomUUID().toString().replace("-", "");
                } else {
                    questionId = last.getQuestionId();
                }
            } else {
                questionId = "Q" + UUID.randomUUID().toString().replace("-", "");
            }
        }
        ChatMessageHistory existHistory = chatMessageHistoryDao.selectBYQuestionId(questionId);
        if (existHistory != null && !Objects.equals(existHistory.getConversationId(), existConversation.getConversationId())) {
            return SysResult.fail("questionId与会话不匹配");
        }
        if (existHistory == null) {
            ChatMessageHistory create = new ChatMessageHistory();
            create.setConversationId(existConversation.getConversationId());
            create.setQuestionId(questionId);
            create.setUserId(existConversation.getUserId());
            create.setHumanCode(existConversation.getHumanCode());
            create.setRoleType(existConversation.getRoleType());
            create.setSystemId(existConversation.getSystemId());
            create.setStatus(true);
            ConversationOrgAttrsSupport.applyFromConversation(create, existConversation);
            create.setCreateTime(now);
            create.setUpdateTime(now);
            create.setPosition(getConversationQuestionCount(existConversation.getConversationId()));
            JSONArray arr = new JSONArray();
            if ("ASSISTANT".equalsIgnoreCase(appendType)) {
                JSONObject assistant = new JSONObject();
                assistant.put("role", "assistant");
                assistant.put("content", text);
                assistant.put("code", conversation.getParams().getOrDefault("code", existConversation.getHumanCode()));
                assistant.put("type", conversation.getParams().getOrDefault("type", "markdown"));
                assistant.put("id", conversation.getParams().getOrDefault("assistantMessageId", questionId + "_1"));
                assistant.put("plugin", conversation.getParams().getOrDefault("plugin", ""));
                arr.add(assistant);
                create.setHasHumanResponse(true);
                create.setIsRead(true);
                create.setLastMessageType("human");
            } else {
                JSONObject user = new JSONObject();
                user.put("userId", String.valueOf(conversation.getUserId()));
                if (StringUtils.isNotEmpty(userName)) {
                    user.put("userName", userName);
                }
                user.put("role", "user");
                user.put("type", conversation.getParams().getOrDefault("type", "text"));
                user.put("content", text);
                arr.add(user);
                create.setHasHumanResponse(false);
                create.setIsRead(true);
                create.setLastMessageType("user");
            }
            create.setMessageCount(arr.size());
            create.setContent(arr.toJSONString());
            create.setParams("{\"source\":\"portal_append\"}");
            chatMessageHistoryDao.insertSelective(create);
        } else {
            JSONArray arr = JSONArray.parseArray(existHistory.getContent());
            if (arr == null) {
                arr = new JSONArray();
            }
            if ("ASSISTANT".equalsIgnoreCase(appendType)) {
                JSONObject assistant = new JSONObject();
                assistant.put("role", "assistant");
                assistant.put("content", text);
                assistant.put("code", conversation.getParams().getOrDefault("code", existConversation.getHumanCode()));
                assistant.put("type", conversation.getParams().getOrDefault("type", "markdown"));
                assistant.put("id", conversation.getParams().getOrDefault("assistantMessageId", questionId + "_" + (arr.size() + 1)));
                assistant.put("plugin", conversation.getParams().getOrDefault("plugin", ""));
                arr.add(assistant);
                existHistory.setHasHumanResponse(true);
                existHistory.setIsRead(false);
                existHistory.setLastMessageType("human");
            } else {
                JSONObject user = new JSONObject();
                user.put("userId", String.valueOf(conversation.getUserId()));
                if (StringUtils.isNotEmpty(userName)) {
                    user.put("userName", userName);
                }
                user.put("role", "user");
                user.put("type", conversation.getParams().getOrDefault("type", "text"));
                user.put("content", text);
                arr.add(user);
                existHistory.setLastMessageType("user");
            }
            existHistory.setContent(arr.toJSONString());
            existHistory.setMessageCount(arr.size());
            existHistory.setUpdateTime(now);
            chatMessageHistoryDao.updateByPrimaryKeySelective(existHistory);
        }
        ChatMessageConversation touch = new ChatMessageConversation();
        touch.setId(existConversation.getId());
        touch.setUpdateTime(now);
        chatMessageConversationDao.updateByPrimaryKeySelective(touch);
        invalidateSessionListCachesForConversation(existConversation);
        JSONObject res = new JSONObject();
        res.put("conversationId", conversation.getConversationId());
        res.put("questionId", questionId);
        return SysResult.success(res);
    }

    private SysResult<?> updateGroupPinStatus(ChatMessageConversationGroup group, int pin) {
        if (group == null || group.getId() == null || group.getUserId() == null) {
            return SysResult.fail("参数错误");
        }
        ChatMessageConversationGroup exist = chatMessageConversationGroupDao.selectByPrimaryKey(group.getId());
        if (exist == null || !Boolean.TRUE.equals(exist.getStatus())) {
            return SysResult.fail("分组不存在");
        }
        if (!Objects.equals(exist.getUserId(), group.getUserId())) {
            return SysResult.fail("无权操作分组");
        }
        ChatMessageConversationGroup update = new ChatMessageConversationGroup();
        update.setId(exist.getId());
        update.setIsPinned(pin);
        update.setPinTime(pin == 1 ? new Date() : null);
        int num = chatMessageConversationGroupDao.updateByPrimaryKeySelective(update);
        if (num > 0) {
            bumpGroupMetaVer(exist.getUserId(), exist.getSystemId());
        }
        return num > 0 ? SysResult.success("操作成功") : SysResult.fail("操作失败");
    }

    private SysResult<?> updateSessionPinStatus(ChatMessageConversation conversation, int pin) {
        if (conversation == null || StringUtils.isEmpty(conversation.getConversationId()) || conversation.getParams() == null) {
            return SysResult.fail("参数错误");
        }
        ChatMessageConversation exist = chatMessageConversationDao.selectByConversationId(conversation.getConversationId());
        if (exist == null) {
            return SysResult.fail("会话不存在");
        }
        Long userId = Long.parseLong(conversation.getParams().get("userId").toString());
        if (!Objects.equals(exist.getUserId(), userId)) {
            return SysResult.fail("无权操作会话");
        }
        ChatMessageConversation update = new ChatMessageConversation();
        update.setId(exist.getId());
        update.setIsPinned(pin);
        update.setSessionPinTime(pin == 1 ? new Date() : null);
        int num = chatMessageConversationDao.updateByPrimaryKeySelective(update);
        if (num > 0) {
            invalidateSessionListCachesForConversation(exist);
        }
        return num > 0 ? SysResult.success("操作成功") : SysResult.fail("操作失败");
    }

    private SysResult<?> batchMoveInternal(ChatMessageConversation conversation, Long targetGroupId) {
        if (conversation == null || conversation.getParams() == null || conversation.getParams().get("conversationIds") == null) {
            return SysResult.fail("参数错误");
        }
        Long userId = Long.parseLong(conversation.getParams().get("userId").toString());
        if (targetGroupId != null && targetGroupId > 0) {
            ChatMessageConversationGroup group = chatMessageConversationGroupDao.selectByPrimaryKey(targetGroupId);
            if (group == null || !Boolean.TRUE.equals(group.getStatus())) {
                return SysResult.fail("分组不存在");
            }
            if (!Objects.equals(group.getUserId(), userId)) {
                return SysResult.fail("无权操作分组");
            }
            conversation.setSystemId(group.getSystemId());
        }
        Integer systemId = resolveSystemIdForBatch(conversation, targetGroupId);
        conversation.setSystemId(systemId);
        conversation.setUserId(userId);
        conversation.setGroupId(targetGroupId);
        List<Long> oldDistinctGroupIds = chatMessageConversationDao.selectDistinctGroupIdsByConversationIds(conversation);
        int num = chatMessageConversationDao.batchUpdateGroupId(conversation);
        if (num > 0 && systemId != null) {
            invalidateBatchGroupMove(userId, systemId, oldDistinctGroupIds, targetGroupId);
        }
        JSONObject res = new JSONObject();
        res.put("successCount", num);
        return SysResult.success(res);
    }

    /**
     * 批量移组时若请求未带 systemId，则从目标分组或首个会话上解析，便于与 SQL 条件一致并正确失效缓存。
     */
    private Integer resolveSystemIdForBatch(ChatMessageConversation conversation, Long targetGroupId) {
        if (conversation.getSystemId() != null) {
            return conversation.getSystemId();
        }
        if (targetGroupId != null && targetGroupId > 0) {
            ChatMessageConversationGroup group = chatMessageConversationGroupDao.selectByPrimaryKey(targetGroupId);
            if (group != null) {
                return group.getSystemId();
            }
        }
        Object raw = conversation.getParams().get("conversationIds");
        if (raw instanceof List<?> ids && !ids.isEmpty()) {
            ChatMessageConversation one = chatMessageConversationDao.selectByConversationId(String.valueOf(ids.get(0)));
            if (one != null) {
                return one.getSystemId();
            }
        }
        return null;
    }

    private long getCacheVersion(String versionKey) {
        Object v = redisCache.getCacheObject(versionKey);
        if (v == null) {
            return 0L;
        }
        if (v instanceof Number) {
            return ((Number) v).longValue();
        }
        return 0L;
    }

    /**
     * 版本号自增后删除「上一版本」对应的数据 key，避免仅靠 TTL 堆积无效缓存。
     * 先 INCR 再删 oldVer=newVer-1，保证与当前线程的失效轮次一致。
     */
    private long incrementConversationCacheVersion(String versionKey) {
        Long v = redisCache.increment(versionKey);
        long newVer = v == null ? 1L : v;
        redisCache.expire(versionKey, GROUP_LIST_CACHE_TTL_DAYS, TimeUnit.DAYS);
        return newVer;
    }

    private void deleteRedisKeysByPattern(String pattern) {
        Collection<String> keys = redisCache.keys(pattern);
        if (keys != null && !keys.isEmpty()) {
            redisCache.deleteObject(keys);
        }
    }

    private void bumpGroupMetaVer(Long userId, Integer systemId) {
        if (userId == null || systemId == null) {
            return;
        }
        long newVer = incrementConversationCacheVersion(RedisConstants.getConversationGroupMetaVerKey(userId, systemId));
        long oldVer = newVer - 1;
        if (oldVer >= 0) {
            redisCache.deleteObject(RedisConstants.getConversationGroupMetaDataKey(userId, systemId, oldVer));
        }
    }

    private void bumpUngroupedVer(Long userId, Integer systemId) {
        if (userId == null || systemId == null) {
            return;
        }
        long newVer = incrementConversationCacheVersion(RedisConstants.getConversationUngroupedVerKey(userId, systemId));
        long oldVer = newVer - 1;
        if (oldVer >= 0) {
            deleteRedisKeysByPattern(RedisConstants.getUngroupedSessionPageCachePattern(userId, systemId, oldVer));
        }
    }

    private void bumpGroupSessionsVer(Long userId, Integer systemId, Long groupId) {
        if (userId == null || systemId == null || groupId == null || groupId <= 0) {
            return;
        }
        long newVer = incrementConversationCacheVersion(RedisConstants.getConversationGroupSessionsVerKey(userId, systemId, groupId));
        long oldVer = newVer - 1;
        if (oldVer >= 0) {
            redisCache.deleteObject(RedisConstants.getConversationGroupSessionsDataKey(userId, systemId, groupId, oldVer));
            deleteRedisKeysByPattern(RedisConstants.getGroupSessionPageCachePattern(userId, systemId, groupId, oldVer));
        }
    }

    /**
     * 按会话当前所属分组，仅失效「未分组列表」或「对应分组内列表」相关缓存，不影响其它分组。
     */
    private void invalidateSessionListCachesForConversation(ChatMessageConversation conv) {
        if (conv == null || conv.getUserId() == null || conv.getSystemId() == null) {
            return;
        }
        long gid = conv.getGroupId() == null ? 0L : conv.getGroupId();
        if (gid == 0L) {
            bumpUngroupedVer(conv.getUserId(), conv.getSystemId());
        } else {
            bumpGroupSessionsVer(conv.getUserId(), conv.getSystemId(), gid);
        }
    }

    /**
     * 新建会话成功后调度异步标题生成（门户 / Webhook 共用）。
     */
    private void scheduleConversationTitleGenerate(ChatMessageConversation conversation) {
        if (conversation == null || StringUtils.isBlank(conversation.getConversationId())) {
            return;
        }
        String provisional = conversation.getTitle();
        String seed = provisional;
        boolean skipLlm = false;
        Map<String, Object> params = conversation.getParams();
        if (params != null) {
            Object seedObj = params.get(PARAM_TITLE_SEED);
            if (seedObj != null && StringUtils.isNotBlank(String.valueOf(seedObj))) {
                seed = String.valueOf(seedObj);
            }
            Object skipObj = params.get(PARAM_SKIP_TITLE_LLM);
            if (skipObj instanceof Boolean b) {
                skipLlm = b;
            } else if (skipObj != null) {
                skipLlm = Boolean.parseBoolean(String.valueOf(skipObj));
            }
        }
        conversationTitleAsyncService.scheduleIfNeeded(TitleGenerateTask.builder()
                .conversationId(conversation.getConversationId())
                .provisionalTitle(provisional)
                .seedContent(seed)
                .userId(conversation.getUserId())
                .systemId(conversation.getSystemId())
                .humanCode(conversation.getHumanCode())
                .skipLlm(skipLlm)
                .build());
    }

    private void touchSessionCachesForMove(Long userId, Integer systemId, Long fromGroupId, Long toGroupId) {
        if (userId == null || systemId == null) {
            return;
        }
        long from = fromGroupId == null ? 0L : fromGroupId;
        long to = toGroupId == null ? 0L : toGroupId;
        if (from == 0L || to == 0L) {
            bumpUngroupedVer(userId, systemId);
        }
        if (from > 0L) {
            bumpGroupSessionsVer(userId, systemId, from);
        }
        if (to > 0L) {
            bumpGroupSessionsVer(userId, systemId, to);
        }
    }

    private void invalidateBatchDeleteCaches(Long userId, Integer systemId, List<Long> distinctGroupIds) {
        if (userId == null || systemId == null) {
            return;
        }
        boolean touchUngrouped = false;
        if (distinctGroupIds != null) {
            for (Long g : distinctGroupIds) {
                if (g == null) {
                    continue;
                }
                if (g == 0L) {
                    touchUngrouped = true;
                } else {
                    bumpGroupSessionsVer(userId, systemId, g);
                }
            }
        }
        if (touchUngrouped) {
            bumpUngroupedVer(userId, systemId);
        }
    }

    private void invalidateBatchGroupMove(Long userId, Integer systemId, List<Long> oldDistinctGroupIds, Long targetGroupId) {
        long target = targetGroupId == null ? 0L : targetGroupId;
        boolean touchUngrouped = target == 0L;
        if (!touchUngrouped && oldDistinctGroupIds != null) {
            for (Long g : oldDistinctGroupIds) {
                if (g != null && g == 0L) {
                    touchUngrouped = true;
                    break;
                }
            }
        }
        if (touchUngrouped) {
            bumpUngroupedVer(userId, systemId);
        }
        if (oldDistinctGroupIds != null) {
            for (Long g : oldDistinctGroupIds) {
                if (g != null && g > 0L) {
                    bumpGroupSessionsVer(userId, systemId, g);
                }
            }
        }
        if (target > 0L) {
            bumpGroupSessionsVer(userId, systemId, target);
        }
    }

    private int sessionListPageQueryHash(ChatMessageConversation c) {
        if (c == null) {
            return 0;
        }
        Long gid = c.getGroupId() != null ? c.getGroupId() : 0L;
        return Objects.hash(
                c.getSystemId(),
                c.getHumanCode(),
                c.getExId(),
                c.getEnterpriseId(),
                c.getRoleType(),
                gid,
                c.getPageNum(),
                c.getPageSize());
    }

    private String getConversionId() {
        String conversationId = Constants.PREFIX_OF_CONVERSATION_ID + UUID.randomUUID().toString().replaceAll("-", "");
        ChatMessageConversation exist = chatMessageConversationDao.selectByConversationId(conversationId);
        if (exist != null) {
            return getConversionId();
        } else {
            return conversationId;
        }
    }

}
