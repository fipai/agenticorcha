package com.nxin.chatbot.llm.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.action.enums.ChannelWebDisplayEnum;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.properties.ZntServiceProperties;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.common.utils.uuid.IdUtils;
import com.nxin.chatbot.conversation.openim.OpenImConfigSupport;
import com.nxin.chatbot.conversation.openim.OpenImDeliverySupport;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.chatbot.conversation.support.StreamLogTags;
import com.nxin.chatbot.sensitiveWord.service.SensitiveWordService;
import com.nxin.chatbot.sensitiveWord.support.ModerationConfigResolver;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.llm.domain.ChatHistory;
import com.nxin.chatbot.llm.domain.LLMCallback;
import com.nxin.chatbot.llm.domain.ReplyData;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.llm.enums.RoleType;
import com.nxin.chatbot.llm.enums.ContentType;
import com.nxin.chatbot.llm.service.AsyncLLMService;
import com.nxin.chatbot.llm.service.ChatHistoryService;
import com.nxin.chatbot.llm.service.ChatStageDetailService;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.chatbot.sse.entity.ChatChannelEvent;
import com.nxin.chatbot.sse.entity.PublishDTO;
import com.nxin.chatbot.sse.entity.Scope;
import com.nxin.chatbot.sse.enums.SSEChannel;
import com.nxin.chatbot.sse.service.SsePushService;
import com.nxin.chatbot.system.service.QlwApiService;
import com.nxin.chatbot.system.vo.QlwPermissionCheckResultVo;
import com.nxin.common.constants.Constants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 大模型消息通道-异步服务
 * 1、消息通道两种：
 * （1）公众号消息：走智农通消息回调接口  zntServiceProperties.sendChatCallback()
 * （2）agenticorcha-console-service 自建SSE消息推送通道
 * 2、处理各模型通道回复内容
 * （1）组织消息结构、处理
 *
 * @author slj
 * @date 2023/09/06 14:06
 **/
@Service
@Slf4j
public class AsyncLLMServiceImpl implements AsyncLLMService {

    /**
     * 匹配url中的appid
     */
    public static final String APPID_REGEX = "appid=(\\d+)";
    public static final String CHILD_ENTERPRISEID_UNREPLACED_SIGN = "childEnterpriseId={";
    public static final String ENV = ConfigService.getAppConfig().getProperty("env", "dev");
    @Resource
    private ZntServiceProperties zntServiceProperties;
    @Resource
    private ChatHistoryService chatHistoryService;
    @Resource
    private QlwApiService qlwApiService;
    @Resource
    private RedisCache redisCache;
    @Resource
    private ChatStageDetailService chatStageDetailService;
    @Resource
    private SsePushService ssePushService;
    @Resource
    private ChatMessageService chatMessageService;
    @Resource
    private SensitiveWordService sensitiveWordService;
    @Resource
    private OpenImDeliverySupport openImDeliverySupport;


    /**
     * 1、猪小慧1.0：异步发送回调给智农通服务
     *
     * @param llmCallback 回调参数
     */
    @Async("asyncServiceExecutor")
    @Override
    @Deprecated
    public void sendCallBackToZnt(LLMCallback llmCallback) {
        log.info("【agent模型回调】 回调内容：{}", llmCallback.toString());
        //0.参数校验
        if (StringUtils.isEmpty(llmCallback.getFeedback_id()) || StringUtils.isEmpty(llmCallback.getType()) || StringUtils.isEmpty(llmCallback.getContent())) {
            log.info("【agent模型回调异常】feedback_id || type || content 不能为null");
            return;
        }
        // 先不使用深拷贝
        String content = llmCallback.getContent();
        //1、处理回调参数
        ReplyData callback = handleChatCallbackAnalysis(llmCallback);
        //2、发送消息
        zntServiceProperties.sendChatCallback(callback);
        //3、储存思考过程
        llmCallback.setContent(content);
        chatStageDetailService.pushThoughtProcessToQueue(llmCallback, ChannelWebDisplayEnum.ANALYSE.getChannelIndex());
    }

    /**
     * 2、异步发送模板回调给智农通服务
     *
     * @param replyData 回调参数
     */
    @Override
    @Async("asyncServiceExecutor")
    public void sendModelReplyToZnt(ReplyData replyData) {
        //2、发送消息
        zntServiceProperties.sendChatCallback(replyData);
    }

    /**
     * 3、异步回调处理：报告通道
     *
     * @param llmCallback 回调参数
     */
    @Override
    @Async("asyncServiceExecutor")
    public void sendCallBackReportToZnt(LLMCallback llmCallback) {
        log.info("【报告模型回调】 回调内容：{}", llmCallback.toString());
        //0.参数校验
        if (StringUtils.isEmpty(llmCallback.getType()) || StringUtils.isEmpty(llmCallback.getContent())) {
            log.warn("【报告模型回调】参数异常：type || content 不能为null");
            return;
        }
        if (StringUtils.isEmpty(llmCallback.getConversation_id()) && StringUtils.isEmpty(llmCallback.getFeedback_id())) {
            log.warn("【报告模型回调】参数异常：conversation_id && feedback_id 不能同时为null");
            return;
        }
        // 先不使用深拷贝
        String content = llmCallback.getContent();
        //1、处理回调参数
        ReplyData callback = handleChatCallbackReport(llmCallback);
        if (null == callback) {
            return;
        }
        //2.0 建立旁路处理流式消息处理--caption  reply：

        //2、发送消息
        zntServiceProperties.sendChatCallback(callback);
        //3、储存思考过程
        llmCallback.setContent(content);
        chatStageDetailService.pushThoughtProcessToQueue(llmCallback, ChannelWebDisplayEnum.REPORT.getChannelIndex());
    }

    /**
     * 5、异步回调 处理 reply - fins h->发送给智农通
     * @param llmCallback 回调参数
     */
    @Override
    @Async("asyncServiceExecutor")
    public void handleZxh2CallBackMessage(LLMCallback llmCallback) {
        log.info("【ZXH2模型回调】 回调内容：{}", llmCallback.toString());
        //0.参数校验
        if (StringUtils.isEmpty(llmCallback.getFeedback_id()) || StringUtils.isEmpty(llmCallback.getType())) {
            log.warn("【ZXH2模型回调】参数异常：Feedback_id || type || content 不能为null");
            return;
        }
        //1、处理回调--统一逻辑
        handleZxh2ChatCallback(llmCallback);
        //3、储存思考过程
        chatStageDetailService.pushThoughtProcessToQueue(llmCallback, ChannelWebDisplayEnum.PIG2.getChannelIndex());

    }

    /**
     * 4、异步回调处理：猪小慧2.0
     *
     * @param llmCallback 回调参数
     */
    @Override
    @Async("asyncServiceExecutor")
    public void handleCallBackReplyToZNT(LLMCallback llmCallback) {
        log.info("【ZXH2模型回调】 回调内容：{}", llmCallback.toString());
        //0.参数校验
        if (StringUtils.isEmpty(llmCallback.getFeedback_id()) || StringUtils.isEmpty(llmCallback.getType())) {
            log.warn("【ZXH2模型回调】参数异常：Feedback_id || type 不能为null");
            return;
        }
        //1、处理回调--统一逻辑处理（报告 及 AI-Agent+Report）
        handleChatReplyToZNT(llmCallback);
        //3、储存思考过程
        chatStageDetailService.pushThoughtProcessToQueue(llmCallback, ChannelWebDisplayEnum.PIG2.getChannelIndex());

    }

    /**
     * 分析通道回调 猪小慧1.0
     *
     * @param llmCallback llmCallback
     * @return ReplyData
     * @Deprecated 弃用 2025-01-01
     */
    @Deprecated(since = "2025-01-01", forRemoval = true)
    private ReplyData handleChatCallbackAnalysis(LLMCallback llmCallback) {
        String roundId = LLMCallback.getRoundId(llmCallback.getFeedback_id());
        String questionId = LLMCallback.getQuestionId(llmCallback.getFeedback_id());
        //1.2 补充 customs
        JSONObject customs = getCustoms(llmCallback.getFeedback_id());
        //1、结束标记-增加聊天记录
        if (llmCallback.getType().equals(CallbackType.FINISH.getCode())) {
            JSONArray ch = llmCallback.getChat_history();
            // 增加大模型聊天记录
            if (null != ch && !ch.isEmpty()) {
                ChatHistory chatHistory = redisCache.getCacheObject(RedisConstants.getAnalysisRoundKey(roundId));
                if (null != chatHistory) {
                    chatHistory.setContent(ch.toJSONString());
                } else {
                    chatHistory = new ChatHistory(roundId, ch.toJSONString(), Byte.parseByte(RoleType.ANALYTIC.getId()));
                }
                chatHistory.setRoleType(Byte.parseByte(RoleType.ANALYTIC.getId()));
                chatHistoryService.addChatHistory(chatHistory);
            }

            //清理功能状态
            FunctionDetail functionWorking = redisCache.getCacheObject(RedisConstants.getRoundFunctionKey(roundId));
            if (null != functionWorking) {
                log.info("【轮次功能状态清理】roundId:[{}]", roundId);
                redisCache.deleteObject(RedisConstants.getRoundFunctionKey(roundId));
            }

            return new ReplyData(CallbackType.FINISH.getCode(), CallbackType.CAPTION.getCode(), roundId, questionId);
        } else if (llmCallback.getType().equals(CallbackType.CAPTION.getCode())) {
            String content = llmCallback.getContent();
            // 2、标记处理
            if (content.contains(":")) {
                String pre = content.substring(0, content.indexOf(":"));
                String end = content.substring(content.indexOf(":"));
                //生产环境
                if ("pro".equals(ENV)) {
                    content = handleContent(pre);

                } else {
                    content = handleContent(pre) + end;
                }
            } else {
                content = handleContent(content);
            }
            llmCallback.setContent(content);
            return new ReplyData(llmCallback.getContent(), llmCallback.getType(), roundId, questionId, customs);
        } else {
            // 3、 回复处理 回复标记
            // 权限处理
            log.info("校验带有appId参数的url的权限 和 过滤childEnterpriseId没有替换的url 开始,table_links:{}, feedback_id:{}", llmCallback.getTable_links(), llmCallback.getFeedback_id());
            JSONArray table_links = llmCallback.getTable_links();
            JSONArray jsonArray = handleTableLinksOfUnReplacedChildEnterpriseId(table_links);
            JSONArray tableLinksByPermission = handleTableLinksByPermission(jsonArray, llmCallback.getFeedback_id());
            log.info("校验带有appId参数的url的权限 和 过滤childEnterpriseId没有替换的url 结束，返回的结果，table_links:{}, feedback_id:{}", tableLinksByPermission, llmCallback.getFeedback_id());
            ReplyData replyData = new ReplyData(llmCallback.getContent(), llmCallback.getType(), roundId, questionId, tableLinksByPermission, llmCallback.getApi_domain());
            replyData.setCustoms(customs);
            return replyData;
        }
    }

    /**
     * 报告通道回调
     *
     * @param llmCallback llmCallback
     * @return ReplyData
     */
    private ReplyData handleChatCallbackReport(LLMCallback llmCallback) {
        // 1、获取Feedback_id
        String feedbackId = llmCallback.getFeedback_id();
        if (null != llmCallback.getFeedback_id()) {
            log.info("【模型回调】参数：feedback_id :{}", feedbackId);
        } else {
            log.info("【报告模型回调】参数：conversation_id :{}", llmCallback.getConversation_id());
            feedbackId = redisCache.getCacheObject(RedisConstants.getReportFeedbackIdByConversationIdKey(llmCallback.getConversation_id()));
            if (null == feedbackId) {
                log.info("【报告分析模型回复】 conversation_id没有对应的feedbackId");
                return null;
            }
        }
        WebhookVo webhookVo = redisCache.getCacheObject(RedisConstants.getWebhookVoByFeedbackIdKey(feedbackId));
        //1.2 补充 customs
        JSONObject customs = getCustoms(feedbackId);
        if (null != llmCallback.getId()) {
            customs.put("replyId", llmCallback.getId());
        } else {
            customs.put("replyId", IdUtils.fastSimpleUUID());
        }
        SSEChannel sseChannel = SSEChannel.BYPASS;
        if (null != customs && !customs.isEmpty()) {
            llmCallback.setHumanCode(customs.getString("humanCode"));
            if (customs.containsKey("sseChannel")) {
                //获取sse通道
                sseChannel = SSEChannel.getChannel(customs.getString("sseChannel"));
            }
        }
        llmCallback.setFeedback_id(feedbackId);
        String roundId = LLMCallback.getRoundId(llmCallback.getFeedback_id());
        String questionId = LLMCallback.getQuestionId(llmCallback.getFeedback_id());
        //2、各类标记处理
        if (llmCallback.getType().equals(CallbackType.GENERATING.getCode())) {
            // 2.3.1 流式发送 reply
            runNextStep(webhookVo, CallbackType.GENERATING, Scope.USER, ContentType.MARKDOWN.getCode(), llmCallback, 0, sseChannel);
            // 流式生成不走智农通回调不入库
            return null;
        } else if (llmCallback.getType().equals(CallbackType.CAPTION.getCode())) {
            // 2.2 标记处理
            if (null != webhookVo && null != webhookVo.getCaptionShow() && webhookVo.getCaptionShow()) {
                runNextStep(webhookVo, CallbackType.CAPTION, Scope.USER, ContentType.TEXT.getCode(), llmCallback, 0, sseChannel);
            }
            return new ReplyData(llmCallback.getContent(), llmCallback.getType(), roundId, questionId, customs);
        } else if (llmCallback.getType().equals(CallbackType.FILE_END.getCode())) {
            String textType = ContentType.MARKDOWN.getCode();
            if (llmCallback.getContent_type().equals(ContentType.PDF.getCode())) {
                textType = ContentType.PDF.getCode();
            }
            return new ReplyData(llmCallback.getContent(), textType, llmCallback.getType(), roundId, questionId, customs);
        } else if (llmCallback.getType().equals(CallbackType.REPLY.getCode())) {
            // 2.3 回复处理（报告通道；敏感词审核仅在 ZXH2 路径处理）
            ReplyData replyData = new ReplyData(llmCallback.getContent(), llmCallback.getType(), roundId, questionId, llmCallback.getTable_links(), llmCallback.getApi_domain());
            if (null != llmCallback.getConstraint()) {
                replyData.setConstraint(llmCallback.getConstraint());
            }
            replyData.setCustoms(customs);
            // 2.3.1 流式发送 reply
            runNextStep(webhookVo, CallbackType.END, Scope.USER, ContentType.MARKDOWN.getCode(), llmCallback, 0, sseChannel);
            runNextStep(webhookVo, CallbackType.REPLY, Scope.USER, ContentType.MARKDOWN.getCode(), llmCallback, 30, sseChannel);
            //报告回复入库 2025-04-25
            chatMessageService.asyncUpdateReplyToChatMessageHistory(webhookVo, llmCallback.getContent(), ContentType.MARKDOWN.getCode(), null, null);
            return replyData;
        } else if (llmCallback.getType().equals(CallbackType.CAPTION_SEARCH.getCode())) {
            // 2.2 标记处理
            ReplyData back = new ReplyData(llmCallback.getContent(), llmCallback.getType(), roundId, questionId, customs);
            // 2.2.1  caption_search
            runNextStep(webhookVo, CallbackType.CAPTION_SEARCH, Scope.USER, ContentType.TEXT.getCode(), llmCallback, 0, sseChannel);
            return back;
        } else if (llmCallback.getType().equals(CallbackType.FINISH.getCode())) {
            // 2.1 结束处理
            //清理 会话id----轮次id key
            redisCache.deleteObject(RedisConstants.getReportConversationIdByRoundIdKey(roundId));
            //清理 会话id----feedback_id key
            redisCache.deleteObject(RedisConstants.getReportFeedbackIdByConversationIdKey(llmCallback.getConversation_id()));
            //清理 轮次id----function key
            redisCache.deleteObject(RedisConstants.getRoundFunctionKey(roundId));
            // 2.1 结束处理
            runNextStep(webhookVo, CallbackType.FINISH, Scope.USER, ContentType.TEXT.getCode(), llmCallback, 400, sseChannel);
            return new ReplyData(CallbackType.FINISH.getCode(), CallbackType.CAPTION.getCode(), roundId, questionId);
        } else {
            return null;
        }
    }

    private void handleZxh2ChatCallback(LLMCallback llmCallback) {
        // 1.1 参数处理 Feedback_id
        String feedbackId = llmCallback.getFeedback_id();
        //1.2 获取问题请求参数 webhookVo
        WebhookVo webhookVo = redisCache.getCacheObject(RedisConstants.getWebhookVoByFeedbackIdKey(feedbackId));
        String roundId =  LLMCallback.getRoundId(llmCallback.getFeedback_id());
        String questionId = LLMCallback.getQuestionId(llmCallback.getFeedback_id());
        if (null == webhookVo) {
            // 从数据库中获取
            String params = chatMessageService.getMessageHistoryParamsByQuestionId(questionId);
            if (null == params) {
                log.error("[回调处理] 未获取到问题参数webhookVo! feedbackId={}", feedbackId);
                return;
            }
            webhookVo = JSONObject.parseObject(params, WebhookVo.class);
        }

        //1.3 补充 customs
        SSEChannel sseChannel = SSEChannel.getChannel(webhookVo.getSseChannel());
        llmCallback.setHumanCode(webhookVo.getHumanCode());
        // 1.4 其它参数
        CallbackType callbackType = CallbackType.getByCode(llmCallback.getType());
        if (null == callbackType) {
            //未支持的类型不处理
            log.error("不支持的回调类型");
            return;
        }
        String contentType = ContentType.TEXT.getCode();
        if (llmCallback.getType().equals(CallbackType.REPLY.getCode())) {
            contentType = ContentType.MARKDOWN.getCode();
        }
        if (null != llmCallback.getContent_type() && llmCallback.getContent_type().equals(ContentType.PDF.getCode())) {
            contentType = ContentType.PDF.getCode();
        }
        long sleepTime = 0;
        if (llmCallback.getType().equals(CallbackType.FINISH.getCode())) {
            sleepTime = 400;
        }


        // 4 智农通消息推送 旁路通道 或 指定发送智农通
        //各类事件
        //2、各类标记处理
        Boolean sendMessageTag = true;
        if (llmCallback.getType().equals(CallbackType.GENERATING.getCode())) {

        } else if (llmCallback.getType().equals(CallbackType.CAPTION.getCode())) {

        } else if (llmCallback.getType().equals(CallbackType.FILE_END.getCode())) {

        } else if (llmCallback.getType().equals(CallbackType.REPLY.getCode())) {
            String agentCode = ModerationConfigResolver.resolveAgentCode(llmCallback.getHumanCode(), webhookVo);
            String publishedReply = sensitiveWordService.filterAnswerBeforePublish(
                llmCallback.getContent(), webhookVo, agentCode);
            llmCallback.setContent(publishedReply);
            //回复入库 2025-12-24
            chatMessageService.asyncUpdateReplyToChatMessageHistory(webhookVo, publishedReply, ContentType.MARKDOWN.getCode(), null, null);
        } else if (llmCallback.getType().equals(CallbackType.CAPTION_SEARCH.getCode())) {
            // 2.2 标记处理
        } else if (llmCallback.getType().equals(CallbackType.FINISH.getCode())) {
            // 2.1 结束处理
            //清理 会话id----轮次id key
            redisCache.deleteObject(RedisConstants.getReportConversationIdByRoundIdKey(roundId));
            //清理 会话id----feedback_id key
            redisCache.deleteObject(RedisConstants.getReportFeedbackIdByConversationIdKey(llmCallback.getConversation_id()));
            //清理 轮次id----function key
            redisCache.deleteObject(RedisConstants.getRoundFunctionKey(roundId));
        } else if (llmCallback.getType().equals(CallbackType.ASYNC_CREATE.getCode())) {
            // 1、创建用户异步任务缓存数据池
            // key: async_task_{boId}, value: {questionId: [asyncTask数组]}
            String boId = webhookVo.getBoId();

            JSONArray asyncTaskList = llmCallback.getAsyncTask();
            //回复id
            String id = IdUtils.fastUUID();
            if (StringUtils.isNotEmpty(boId) && null != asyncTaskList && !asyncTaskList.isEmpty()) {
                try {
                    String cacheKey = RedisConstants.getAsyncTaskUserKey(boId);
                    JSONObject taskCache = redisCache.getCacheObject(cacheKey);

                    // 如果缓存不存在，创建新的缓存对象
                    if (null == taskCache) {
                        taskCache = new JSONObject();
                    }
                    for (int i = 0; i < asyncTaskList.size(); i++) {
                        asyncTaskList.getJSONObject(i).put("replyId", id);
                    }
                    // 将当前问题的异步任务列表放入缓存
                    if (!taskCache.containsKey(questionId)) {
                        taskCache.put(questionId, asyncTaskList);
                    } else {
                        taskCache.getJSONArray(questionId).addAll(asyncTaskList);
                    }
                    // 保存到Redis，设置过期时间为5小时（与异步通道连接时长一致）
                    redisCache.setCacheObject(cacheKey, taskCache, 5L, TimeUnit.HOURS);
                    llmCallback.setAsyncTask(asyncTaskList);
                    llmCallback.setAsyncCount(taskCache.size());
                    // 2、异步保存异步任务状态数据到数据库
                    // 将异步任务数据保存到对应questionId的聊天记录content内匹配的数字人回复数据内
                    // 通过id精确匹配对应的回复（支持多回复场景）
                    chatMessageService.updateAsyncTaskToChatMessageHistory(CallbackType.ASYNC_CREATE, questionId, id, asyncTaskList);

                    log.info("[异步任务创建] boId={}, questionId={}, asyncTaskCount={}", boId, questionId, asyncTaskList.size());
                } catch (RuntimeException e) {
                    log.error("[异步任务创建失败] boId={}, questionId={}, error={}", boId, questionId, e.getMessage(), e);
                }
            } else {
                log.warn("[异步任务创建] 参数异常: boId={}, questionId={}, asyncTaskList为空", boId, questionId);
            }
        } else if (llmCallback.getType().equals(CallbackType.ASYNC_REPLY.getCode())) {
            // 1、从异步任务池内获取对应任务并更新
            String boId = webhookVo.getBoId();
            JSONArray asyncTaskList = llmCallback.getAsyncTask();

            if (StringUtils.isNotEmpty(boId) && StringUtils.isNotEmpty(questionId) && null != asyncTaskList && !asyncTaskList.isEmpty()) {
                try {
                    String cacheKey = RedisConstants.getAsyncTaskUserKey(boId);
                    JSONObject taskCache = redisCache.getCacheObject(cacheKey);
                    String replyId = "-1";
                    boolean taskMatched = false;
                    
                    // 优先尝试从回调中获取replyId（容错处理）
                    if (StringUtils.isNotEmpty(llmCallback.getId())) {
                        replyId = llmCallback.getId();
                        log.info("[ASYNC_REPLY] 从回调中获取replyId: {}", replyId);
                    }
                    
                    // 尝试从回调任务中获取replyId
                    if ("-1".equals(replyId) && !asyncTaskList.isEmpty()) {
                        JSONObject firstTask = asyncTaskList.getJSONObject(0);
                        if (firstTask.containsKey("replyId") && StringUtils.isNotEmpty(firstTask.getString("replyId"))) {
                            replyId = firstTask.getString("replyId");
                            log.info("[ASYNC_REPLY] 从回调任务中获取replyId: {}", replyId);
                        }
                    }
                    
                    if (null != taskCache && taskCache.containsKey(questionId)) {
                        // 获取原有的异步任务列表
                        JSONArray existingTaskList = taskCache.getJSONArray(questionId);
                        log.info("[ASYNC_REPLY]---existingTaskList--->{}", existingTaskList);
                        if (null != existingTaskList) {
                            // 根据code匹配并更新任务状态
                            for (int i = 0; i < asyncTaskList.size(); i++) {
                                JSONObject incomingTask = asyncTaskList.getJSONObject(i);
                                String taskCode = incomingTask.getString("code");
                                String incomingReplyId = incomingTask.getString("replyId");
                                
                                // 在原有任务列表中查找匹配的任务（优先通过code匹配，其次通过replyId匹配）
                                for (int j = 0; j < existingTaskList.size(); j++) {
                                    JSONObject existingTask = existingTaskList.getJSONObject(j);
                                    String existingCode = existingTask.getString("code");
                                    String existingReplyId = existingTask.getString("replyId");
                                    
                                    // 匹配条件：code相同 或 (replyId相同且replyId不为空)
                                    boolean codeMatch = taskCode.equals(existingCode);
                                    boolean replyIdMatch = StringUtils.isNotEmpty(incomingReplyId) && 
                                                          StringUtils.isNotEmpty(existingReplyId) && 
                                                          incomingReplyId.equals(existingReplyId);
                                    
                                    if (codeMatch || replyIdMatch) {
                                        taskMatched = true;
                                        // 如果通过replyId匹配但code不同，更新code（容错处理）
                                        if (!codeMatch && replyIdMatch) {
                                            log.warn("[ASYNC_REPLY] code不匹配但replyId匹配，更新code: 原有code={}, 新code={}, replyId={}", 
                                                    existingCode, taskCode, incomingReplyId);
                                            existingTask.put("code", taskCode);
                                        }
                                        
                                        // 更新replyId（优先使用回调中的replyId）
                                        if (StringUtils.isNotEmpty(incomingReplyId)) {
                                            replyId = incomingReplyId;
                                            existingTask.put("replyId", incomingReplyId);
                                        } else if (StringUtils.isNotEmpty(existingReplyId)) {
                                            replyId = existingReplyId;
                                        }
                                        
                                        // 更新任务状态：process、endTime、reply
                                        existingTask.put("process", incomingTask.getString("process"));
                                        if (incomingTask.containsKey("endTime")) {
                                            existingTask.put("endTime", incomingTask.getString("endTime"));
                                        } else if (incomingTask.containsKey("time")) {
                                            existingTask.put("endTime", incomingTask.getString("time"));
                                        } else {
                                            existingTask.put("endTime", String.valueOf(System.currentTimeMillis()));
                                        }
                                        
                                        // 更新createTime（如果回调中有）
                                        if (incomingTask.containsKey("createTime")) {
                                            existingTask.put("createTime", incomingTask.getString("createTime"));
                                        }
                                        
                                        // 更新或追加reply数组
                                        if (incomingTask.containsKey("reply")) {
                                            JSONArray newReplyList = incomingTask.getJSONArray("reply");
                                            if (null != newReplyList && !newReplyList.isEmpty()) {
                                                // 如果原有任务有reply数组，追加；否则新建
                                                if (existingTask.containsKey("reply")) {
                                                    JSONArray existingReplyList = existingTask.getJSONArray("reply");
                                                    if (null == existingReplyList) {
                                                        existingReplyList = new JSONArray();
                                                    }
                                                    existingReplyList.addAll(newReplyList);
                                                    existingTask.put("reply", existingReplyList);
                                                } else {
                                                    existingTask.put("reply", newReplyList);
                                                }
                                            }
                                        }
                                        break; // 找到匹配的任务后跳出内层循环
                                    }
                                }
                            }
                            
                            log.info("[ASYNC_REPLY]---匹配结果: taskMatched={}, replyId={}, incomingTaskList={}", 
                                    taskMatched, replyId, asyncTaskList);
                            
                            // 如果匹配到任务，更新缓存和数据库
                            if (taskMatched && !"-1".equals(replyId)) {
                                // 移除已完成的任务（process != 1 表示已完成）
                                JSONArray unFinishedTaskList = new JSONArray();
                                for (int i = 0; i < existingTaskList.size(); i++) {
                                    JSONObject task = existingTaskList.getJSONObject(i);
                                    // process == 1 表示未完成，需要保留；process != 1 表示已完成，需要移除
                                    int process = task.getIntValue("process");
                                    if (process == 1) {
                                        unFinishedTaskList.add(task);
                                    } else {
                                        log.debug("[ASYNC_REPLY] 移除已完成任务: code={}, replyId={}, process={}", 
                                                task.getString("code"), task.getString("replyId"), process);
                                    }
                                }
                                
                                // 计算未完成的任务数量
                                int unFinishedCount = unFinishedTaskList.size();
                                
                                // 更新缓存：如果还有未完成的任务，更新任务列表；否则从缓存中移除该questionId
                                if (unFinishedCount > 0) {
                                    taskCache.put(questionId, unFinishedTaskList);
                                    log.info("[ASYNC_REPLY] 更新任务列表，剩余未完成任务数: {}", unFinishedCount);
                                } else {
                                    taskCache.remove(questionId);
                                    log.info("[ASYNC_REPLY] 所有任务已完成，从缓存中移除questionId: {}", questionId);
                                }
                                redisCache.setCacheObject(cacheKey, taskCache, 5L, TimeUnit.HOURS);
                                
                                // 更新llmCallback：使用更新后的任务列表（包含所有任务，包括已完成的）
                                // 注意：推送给前端时，仍使用包含已完成任务的完整列表，以便前端显示完整状态
                                llmCallback.setAsyncTask(existingTaskList);
                                // asyncCount 是未完成的任务数量
                                llmCallback.setAsyncCount(unFinishedCount);
                                llmCallback.setId(replyId);
                                // 2、异步保存异步任务状态数据到数据库
                                // 将异步任务数据保存到对应questionId的聊天记录content内匹配的数字人回复数据内
                                // 通过id精确匹配对应的回复（支持多回复场景）
                                chatMessageService.updateAsyncTaskToChatMessageHistory(CallbackType.ASYNC_REPLY, questionId, replyId, existingTaskList);
                                log.info("[异步任务更新] boId={}, questionId={}, replyId={}, updatedTaskCount={}", 
                                        boId, questionId, replyId, asyncTaskList.size());
                            } else if (!taskMatched && !"-1".equals(replyId)) {
                                // 容错处理：如果缓存中没有匹配的任务，但回调中有replyId和完整数据，直接使用回调数据
                                log.warn("[ASYNC_REPLY] 缓存中未找到匹配任务，但回调中有replyId，使用回调数据: replyId={}, questionId={}", 
                                        replyId, questionId);
                                llmCallback.setId(replyId);
                                // 直接使用回调中的任务数据更新数据库
                                chatMessageService.updateAsyncTaskToChatMessageHistory(CallbackType.ASYNC_REPLY, questionId, replyId, asyncTaskList);
                            } else {
                                log.warn("[ASYNC_REPLY] 无法匹配任务: taskMatched={}, replyId={}, questionId={}", 
                                        taskMatched, replyId, questionId);
                                sendMessageTag = false;
                            }
                        } else {
                            // 缓存中存在questionId但任务列表为空，使用回调数据
                            if (!"-1".equals(replyId)) {
                                log.warn("[ASYNC_REPLY] 缓存中任务列表为空，使用回调数据: replyId={}, questionId={}", replyId, questionId);
                                llmCallback.setId(replyId);
                                chatMessageService.updateAsyncTaskToChatMessageHistory(CallbackType.ASYNC_REPLY, questionId, replyId, asyncTaskList);
                            } else {
                                sendMessageTag = false;
                            }
                        }
                    } else {
                        // 缓存中不存在questionId，但回调中有replyId，使用回调数据（容错处理）
                        if (!"-1".equals(replyId)) {
                            log.warn("[ASYNC_REPLY] 缓存中未找到questionId，但回调中有replyId，使用回调数据: replyId={}, questionId={}", 
                                    replyId, questionId);
                            llmCallback.setId(replyId);
                            // 直接使用回调中的任务数据更新数据库
                            chatMessageService.updateAsyncTaskToChatMessageHistory(CallbackType.ASYNC_REPLY, questionId, replyId, asyncTaskList);
                        } else {
                            log.warn("[异步任务更新] 缓存中未找到对应任务且回调中无replyId: boId={}, questionId={}", boId, questionId);
                            sendMessageTag = false;
                        }
                    }
                } catch (RuntimeException e) {
                    log.error("[异步任务更新失败] boId={}, questionId={}, error={}", boId, questionId, e.getMessage(), e);
                    // 异常情况下，如果回调中有replyId，仍然尝试推送
                    if (StringUtils.isNotEmpty(llmCallback.getId())) {
                        log.info("[ASYNC_REPLY] 异常情况下使用回调中的replyId: {}", llmCallback.getId());
                    } else {
                        sendMessageTag = false;
                    }
                }
            } else {
                log.warn("[异步任务更新] 参数异常: boId={}, questionId={}, asyncTaskList为空", boId, questionId);
                sendMessageTag = false;
            }
        }
        // 3、消息推送
        if (llmCallback.getType().equals(CallbackType.ASYNC_REPLY.getCode())) {
            log.info("async_reply-[sendMessageTag={}]------>llmCallback={},",sendMessageTag, llmCallback.toString());
        }
        if (sendMessageTag) {
            runNextStep(webhookVo, callbackType, Scope.USER, contentType, llmCallback, sleepTime, sseChannel);
            // 4、openIm 投递：与 SSE 通道无关，msgInput 含 openIm 且 REPLY 时触发
            if (OpenImConfigSupport.parse(webhookVo.getMsgInput()).isPresent()
                    && CallbackType.REPLY.getCode().equals(llmCallback.getType())) {
                openImDeliverySupport.deliverReplyIfPresent(webhookVo, llmCallback.getContent());
            }
            // 5、智农通 / im-hook 通用回调（仅 BYPASS）
            if (sseChannel.equals(SSEChannel.BYPASS)
                    && (OpenImConfigSupport.parse(webhookVo.getMsgInput()).isEmpty()
                    || !CallbackType.FINISH.getCode().equals(llmCallback.getType()))) {
                ReplyData replyData = new ReplyData(llmCallback, webhookVo);
                zntServiceProperties.sendChatCallback(replyData);
            }
        }
    }

    private void handleChatReplyToZNT(LLMCallback llmCallback) {
        // 1.1 参数处理 Feedback_id
        String feedbackId = llmCallback.getFeedback_id();
        //1.2 获取问题请求参数 webhookVo
        WebhookVo webhookVo = llmCallback.getWebhookVo();
        if (null == webhookVo) {
            webhookVo = redisCache.getCacheObject(RedisConstants.getWebhookVoByFeedbackIdKey(feedbackId));
            if (null == webhookVo) {
                // 从数据库中获取
                String params = chatMessageService.getMessageHistoryParamsByQuestionId(LLMCallback.getQuestionId(llmCallback.getFeedback_id()));
                if (null == params) {
                    log.error("[回调处理] 未获取到问题参数webhookVo! feedbackId={}", feedbackId);
                    return;
                }
                webhookVo = JSONObject.parseObject(params, WebhookVo.class);
            }
        }
        //1.3 补充 customs
        llmCallback.setHumanCode(webhookVo.getHumanCode());

        // 4 智农通消息推送 旁路通道 或 指定发送智农通
        //各类事件
        //2、各类标记处理
        if (llmCallback.getType().equals(CallbackType.GENERATING.getCode())) {

        } else if (llmCallback.getType().equals(CallbackType.CAPTION.getCode())) {

        } else if (llmCallback.getType().equals(CallbackType.FILE_END.getCode())) {

        } else if (llmCallback.getType().equals(CallbackType.REPLY.getCode())) {
            // 2.4 回复处理
            if (OpenImConfigSupport.parse(webhookVo.getMsgInput()).isPresent()) {
                openImDeliverySupport.deliverReplyIfPresent(webhookVo, llmCallback.getContent());
            } else {
                ReplyData replyData = new ReplyData(llmCallback, webhookVo);
                zntServiceProperties.sendChatCallback(replyData);
            }

        } else if (llmCallback.getType().equals(CallbackType.CAPTION_SEARCH.getCode())) {

        } else if (llmCallback.getType().equals(CallbackType.FINISH.getCode())) {
            // 2.6 finish：有 openIm 时不投递 IM
            if (OpenImConfigSupport.parse(webhookVo.getMsgInput()).isEmpty()) {
                ReplyData replyData = new ReplyData(llmCallback, webhookVo);
                zntServiceProperties.sendChatCallback(replyData);
            }
        } else {
            // 2.7 其它
            ReplyData replyData = new ReplyData(llmCallback, webhookVo);
            zntServiceProperties.sendChatCallback(replyData);
        }
    }

    /**
     * 处理返回取 （） 内的文字
     *
     * @param content 描述
     * @return 括号内文字
     */
    private String handleContent(String content) {
        if (StringUtils.isEmpty(content)) {
            return "";
        }
        if (content.contains("(") && content.contains(")")) {
            return content.substring(content.indexOf("(") + 1, content.indexOf(")"));
        }
        return content;
    }

    /**
     * 校验table_links的权限
     * 根据appId校验 如果没有权限则返回空
     *
     * @param tableLinks 相关链接
     * @param feedbackId 回调串
     * @return 有权限的 table_links
     */
    private JSONArray handleTableLinksByPermission(JSONArray tableLinks, String feedbackId) {
        if (CollectionUtils.isEmpty(tableLinks)) {
            return tableLinks;
        }
        if (StringUtils.isBlank(feedbackId)) {
            log.warn("feedbackId is empty, tableLinks:【{}】", tableLinks);
            return tableLinks;
        }
        try {
            // 从缓存获取不到用户信息则返回空列表
            Object userCache = redisCache.getCacheObject(RedisConstants.FEEDBACK_ID_AUTHORIZATION + feedbackId);
            if (null == userCache) {
                log.warn("cache key:【{}】不存在", RedisConstants.FEEDBACK_ID_AUTHORIZATION + feedbackId);
                return new JSONArray();
            }
            HashMap<String, JSONObject> appIdAndItemMap = new HashMap<>();
            for (Object tableLink : tableLinks) {
                JSONObject jsonObject = JSONObject.parseObject(JSONObject.toJSONString(tableLink));
                String link_of_table = jsonObject.getString(Constants.LINK_OF_TABLE);
                if (StringUtils.isBlank(link_of_table)) {
                    continue;
                }
                Pattern compile = Pattern.compile(APPID_REGEX);
                Matcher matcher = compile.matcher(link_of_table);
                // 只要出现的第一个
                boolean find = matcher.find();
                log.info("table 匹配的结果是：【{}】, links：【{}】", find, link_of_table);
                if (find) {
                    String appId = matcher.group(1);
                    appIdAndItemMap.put(appId, jsonObject);
                }
            }
            if (!appIdAndItemMap.keySet().isEmpty()) {
                String menus = String.join(",", appIdAndItemMap.keySet());
                Set<JSONObject> containAppIdItemSet = new HashSet<>(appIdAndItemMap.values());
                JSONObject jsonObject = JSONObject.parseObject(userCache.toString());
                String userId = jsonObject.getString("userId");
                String enterpriseId = jsonObject.getString("enterpriseId");
                // 获取企联网菜单权限集合
                Map<String, QlwPermissionCheckResultVo> qlwPermissionMap = qlwApiService.checkQlwPermissionList(
                        userId, enterpriseId, menus);
                log.info("checkQlwPermissionList, userId:{},enterpriseId:{}, resultList: {}", userId, enterpriseId, qlwPermissionMap);
                // 权限中心如果请求异常 带有appId的地址全部清除
                if (CollectionUtils.isEmpty(qlwPermissionMap)) {
                    return removeUrl(tableLinks, containAppIdItemSet);
                }
                return removeLinkOfWithoutPermission(tableLinks, qlwPermissionMap, appIdAndItemMap);
            }
        } catch (RuntimeException e) {
            log.error("根据权限处理带有appId的地址异常", e);
        }
        return tableLinks;

    }


    /**
     * 处理childEnterpriseId没有被替换的地址
     *
     * @param tableLinks tableLinks
     * @return tableLinks
     */
    private JSONArray handleTableLinksOfUnReplacedChildEnterpriseId(JSONArray tableLinks) {
        if (CollectionUtils.isEmpty(tableLinks)) {
            return tableLinks;
        }
        try {
            Iterator<Object> iterator = tableLinks.iterator();
            while (iterator.hasNext()) {
                Object next = iterator.next();
                JSONObject jsonObject = JSONObject.parseObject(JSONObject.toJSONString(next));
                String link_of_table = jsonObject.getString(Constants.LINK_OF_TABLE);
                if (StringUtils.isEmpty(link_of_table)) {
                    continue;
                }
                if (link_of_table.contains(CHILD_ENTERPRISEID_UNREPLACED_SIGN)) {
                    iterator.remove();
                }
            }
            return tableLinks;
        } catch (RuntimeException e) {
            log.error("处理childEnterpriseId没有处理的url异常", e);
        }
        return tableLinks;
    }

    /**
     * 移除没有权限的table link
     *
     * @param tableLinks          tableLinks
     * @param permissionResultMap 权限集合
     * @param appIdAndItemMap     appIdAndItemMap
     * @return tableLinks
     */
    private JSONArray removeLinkOfWithoutPermission(JSONArray tableLinks, Map<String, QlwPermissionCheckResultVo> permissionResultMap, HashMap<String, JSONObject> appIdAndItemMap) {
        HashSet<JSONObject> withoutPermissionUrl = new HashSet<>();
        for (Map.Entry<String, QlwPermissionCheckResultVo> entry : permissionResultMap.entrySet()) {
            QlwPermissionCheckResultVo value = entry.getValue();
            boolean withoutPermission = (Integer.parseInt(value.getCDictCode())) <= 0;
            if (withoutPermission) {
                JSONObject item = appIdAndItemMap.get(entry.getKey());
                if (null == item) {
                    log.warn("通过menuId:{}获取的item为空!", entry.getKey());
                    continue;
                }
                withoutPermissionUrl.add(item);
            }
        }
        return removeUrl(tableLinks, withoutPermissionUrl);
    }


    /**
     * 移除removeLinkSet中的元素
     *
     * @param tableLinks    tableLinks
     * @param removeLinkSet 移除
     * @return tableLinks
     */
    private JSONArray removeUrl(JSONArray tableLinks, Set<JSONObject> removeLinkSet) {
        if (CollectionUtils.isEmpty(removeLinkSet)) {
            return tableLinks;
        }
        HashSet<String> removeUrlSet = new HashSet<>();
        for (JSONObject jsonObject : removeLinkSet) {
            String url = jsonObject.getString(Constants.LINK_OF_TABLE);
            if (StringUtils.isBlank(url)) {
                continue;
            }
            removeUrlSet.add(url);
        }
        Iterator<Object> iterator = tableLinks.iterator();
        while (iterator.hasNext()) {
            Object next = iterator.next();
            JSONObject jsonObject = JSONObject.parseObject(JSONObject.toJSONString(next));
            String url = jsonObject.getString(Constants.LINK_OF_TABLE);
            if (removeUrlSet.contains(url)) {
                iterator.remove();
            }
        }
        return tableLinks;
    }

    public void runNextStep(WebhookVo webhookVo, CallbackType callbackType, Scope scope, String contentType, LLMCallback llmCallback, long sleepTime, SSEChannel sseChannel) {
        if (sleepTime > 0) {
            try {
                Thread.sleep(sleepTime);
            } catch (InterruptedException e) {
                log.error("线程休眠异常，event={},异常信息={}", callbackType.getCode(), e.getLocalizedMessage());
            }
        }
        log.info("{}runNextStep:{},回复：{},time:{}", StreamLogTags.PREFIX, callbackType.getCode(), llmCallback.getContent(), System.currentTimeMillis());
        this.sendChatChannelMessage(webhookVo, callbackType, scope, contentType, llmCallback, sseChannel);
    }

    public void sendChatChannelMessage(WebhookVo webhookVo, CallbackType callbackType, Scope scope, String type, LLMCallback llmCallback, SSEChannel sseChannel) {
        long createTime = safeCreateTime(webhookVo);
        PublishDTO publishDTO = new PublishDTO();
        publishDTO.setTitle(callbackType.getName());
        publishDTO.setScope(scope);
        publishDTO.setTarget(webhookVo.getQuestionId());
        ChatChannelEvent channelEvent = new ChatChannelEvent(
                callbackType.getCode(),
                System.currentTimeMillis(),
                webhookVo.getQuestionId(),
                webhookVo.getConversationId(),
                llmCallback.getHumanCode(),
                type,
                callbackType.equals(CallbackType.END) ? "end" : null != llmCallback.getContent()? llmCallback.getContent():"",
                webhookVo.getPosition(),
                createTime,
                llmCallback.getTable_links(),
                llmCallback.getApi_domain(),
                llmCallback.getConstraint()
        );
        if (llmCallback.getType().equals(CallbackType.CAPTION_SEARCH.getCode()) && null != llmCallback.getSearch_result()) {
            channelEvent.setSearchResult(llmCallback.getSearch_result());
        }
        // 设置异步任务数据
        if (null != llmCallback.getAsyncTask()) {
            channelEvent.setAsyncTask(llmCallback.getAsyncTask());
        }
        if (null != llmCallback.getAsyncCount()) {
            channelEvent.setAsyncCount(llmCallback.getAsyncCount());
        }
        // ASYNC_REPLY 使用 boId 作为 targetId（异步任务通知）
        if (llmCallback.getType().equals(CallbackType.ASYNC_REPLY.getCode())) {
            ssePushService.push(SSEChannel.ASYNC, webhookVo.getBoId(), channelEvent);
        } else {
            ssePushService.push(sseChannel, webhookVo.getQuestionId(), channelEvent);
        }
    }

    private static long safeCreateTime(WebhookVo webhookVo) {
        if (webhookVo == null || StringUtils.isBlank(webhookVo.getCreateTime())) {
            return System.currentTimeMillis();
        }
        try {
            return Long.parseLong(webhookVo.getCreateTime());
        } catch (RuntimeException ignored) {
            return System.currentTimeMillis();
        }
    }

    public JSONObject getCustoms(String feedbackId) {
        String key = RedisConstants.getFeedbackIdKey(feedbackId);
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

}
