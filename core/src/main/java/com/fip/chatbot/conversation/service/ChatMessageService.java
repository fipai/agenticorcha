package com.nxin.chatbot.conversation.service;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.domain.ChatMessageConversationGroup;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.llm.enums.CallbackType;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import com.nxin.common.entity.SysResult;

import java.util.HashMap;

/**
 * chat 聊天消息处理服务
 * slj 2024-10-22
 * 1.0
 */
public interface ChatMessageService {

    /**
     * 保存聊天消息（同步，定时任务等需先落库再触发通道时使用）
     *
     * @param chatMessageHistory 聊天消息
     */
    void saveChatMessageHistory(ChatMessageHistory chatMessageHistory);

    /**
     * 保存聊天消息
     *
     * @param chatMessageHistory 聊天消息
     */
    void asyncSaveChatMessageHistory(ChatMessageHistory chatMessageHistory);
    /**
     * 修改聊天消息
     *
     * @param chatMessageHistory 聊天消息
     */
    void asyncUpdateReplyToChatMessageHistory(ChatMessageHistory chatMessageHistory);

    /**
     * 保存会话（同步，定时任务等需先落库再触发通道时使用）
     *
     * @param chatMessageConversation 会话
     */
    void saveConversation(ChatMessageConversation chatMessageConversation);

    /**
     * 会话标题回填后失效列表缓存（供异步标题生成调用）。
     */
    void invalidateSessionListCaches(ChatMessageConversation conversation);

    /**
     * 保存会话
     * @param chatMessageConversation 会话
     */
    void asyncSaveConversation(ChatMessageConversation chatMessageConversation);

    /**
     * 更新会话统计（异步任务/主动推送回复后：未读+1）
     */
    void updateConversationStatsAfterAsyncReply(String conversationId);

    /**
     * 爱思 claw 主动推送：写入 assistant 会话历史并更新未读/消息统计。
     */
    void appendAisiclawPushMessage(
            String conversationId,
            Long userId,
            String humanCode,
            Integer roleType,
            Integer systemId,
            String markdownText
    );

    /**
     * 获取会话问题数量
     * @param conversationId 会话id
     * @return 问题数量
     */
    int getConversationQuestionCount(String conversationId);

    void asyncUpdateReplyToChatMessageHistory(WebhookVo webhookVo, String reply, String contentType, HashMap<String,Long> tokens, JSONObject extraParams);

    /**
     * 前台：会话列表（conversation_type=1 正常会话 + 3 爱思 claw 推送会话）
     * @param chatMessageConversation chatMessageConversation
     * @return 会话列表
     */
    SysResult<?> getPortalChatSessionList(ChatMessageConversation chatMessageConversation);

    /**
     * 前台：历史任务会话列表（仅 conversation_type=2）
     * @param chatMessageConversation chatMessageConversation
     * @return 历史任务会话列表（含任务定义信息）
     */
    SysResult<?> getTaskHistorySessionList(ChatMessageConversation chatMessageConversation);

    /**
     * 前台：获取会话详情
     * @param chatMessageConversation 查询条件（conversationId、userId 必填）
     * @return 会话详情
     */
    SysResult<?> getPortalChatSessionDetail(ChatMessageConversation chatMessageConversation);

    /**
     * 前台：会话编辑
     * @param chatMessageConversation chatMessageConversation
     * @return 结果
     */
    SysResult<?> updatePortalChatSession(ChatMessageConversation chatMessageConversation);
    /**
     * 前台：会话删除
     * @param chatMessageConversation chatMessageConversation
     * @return 结果
     */
    SysResult<?> deletePortalChatSession(ChatMessageConversation chatMessageConversation);

    /**
     * 前台：批量删除个人会话
     * @param chatMessageConversation params.conversationIds 必填
     * @return successCount
     */
    SysResult<?> batchDeletePortalChatSession(ChatMessageConversation chatMessageConversation);

    /**
     * 前台：获取会话消息列表。
     * historyId 可选，传入时列表仅查询 id 小于该游标的历史消息；countTotal 仍为会话总条数。
     *
     * @param chatMessageConversation 查询条件
     * @return countTotal + list
     */
    SysResult<?> getPortalChatSessionMessageList(ChatMessageConversation chatMessageConversation);

    /**
     * 内网：获取会话消息列表，支持 endTimestamp（毫秒）；不校验会话归属。
     *
     * @param chatMessageConversation 查询条件
     * @return countTotal + list
     */
    SysResult<?> getInternalChatSessionMessageList(ChatMessageConversation chatMessageConversation);


    /**
     * 前台：获取会话消息详情。
     * historyId 可选，传入时列表仅查询 id 小于该游标的历史消息；countTotal 仍为会话总条数。
     *
     * @param chatMessageConversation 查询条件
     * @return countTotal + list
     */
    SysResult<?> getPortalChatSessionMessageDetail(ChatMessageConversation chatMessageConversation);

    /**
     *  前台：创建会话
     * @param chatMessageConversation chatMessageConversation
     * @return 结果
     */
    SysResult<?> createPortalChatSession(ChatMessageConversation chatMessageConversation);

    /**
     * 前台：获取搜索结果
     * @param questionId 问题id
     * @return 结果
     */
    SysResult<?> getPortalChatHistorySearchResult(String questionId);

    /**
     * 前台：用户端上报会话已读
     * @param chatMessageConversation 会话信息（需要包含conversationId和userId）
     * @return 结果
     */
    SysResult<?> reportConversationRead(ChatMessageConversation chatMessageConversation);

    String getMessageHistoryParamsByQuestionId(String questionId);

    /**
     * 更新聊天记录中的异步任务数据
     * 将异步任务数据保存到对应questionId的聊天记录content内指定数字人回复数据内
     *
     * @param callbackType  事件类型
     * @param questionId    问题ID
     * @param id            回复id（用于匹配对应的assistant回复，如果为null则使用第一个或最新的）
     * @param asyncTaskList 异步任务列表
     */
    void updateAsyncTaskToChatMessageHistory(CallbackType callbackType, String questionId, String id, JSONArray asyncTaskList);

    SysResult<?> createConversationGroup(ChatMessageConversationGroup group);

    SysResult<?> updateConversationGroup(ChatMessageConversationGroup group);

    SysResult<?> deleteConversationGroup(ChatMessageConversationGroup group);

    SysResult<?> pinConversationGroup(ChatMessageConversationGroup group);

    SysResult<?> unpinConversationGroup(ChatMessageConversationGroup group);

    SysResult<?> getConversationGroupList(ChatMessageConversationGroup group);

    SysResult<?> moveSessionToGroup(ChatMessageConversation conversation);

    SysResult<?> batchMoveSessionToGroup(ChatMessageConversation conversation);

    SysResult<?> batchRemoveSessionFromGroup(ChatMessageConversation conversation);

    SysResult<?> pinSession(ChatMessageConversation conversation);

    SysResult<?> unpinSession(ChatMessageConversation conversation);

    SysResult<?> getGroupSessionList(ChatMessageConversation conversation);

    SysResult<?> getUngroupedSessionList(ChatMessageConversation conversation);

    SysResult<?> appendSessionHistory(ChatMessageConversation conversation);
}
