package com.nxin.chatbot.conversation.dao;

import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ChatMessageConversationDao {
    int deleteByPrimaryKey(Long id);

    int insert(ChatMessageConversation record);

    int insertSelective(ChatMessageConversation record);

    ChatMessageConversation selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(ChatMessageConversation record);

    int updateByPrimaryKey(ChatMessageConversation record);

    int getPortalChatSessionListCountTotal(ChatMessageConversation record);

    List<ChatMessageConversation> getPortalChatSessionList(ChatMessageConversation record);

    int countTaskConversationByUser(ChatMessageConversation record);

    List<ChatMessageConversation> listTaskConversationByUser(ChatMessageConversation record);

    List<String> listUnreadTaskConversationIdsByUser(ChatMessageConversation record);

    ChatMessageConversation selectByConversationId(String conversationId);

    /**
     * OpenClaw 主动推送：按用户 + 数字人 + conversation_type=3 查询爱思 claw 推送会话
     */
    ChatMessageConversation selectAisiclawPushConversation(
            @Param("userId") Long userId,
            @Param("humanCode") String humanCode,
            @Param("conversationType") Integer conversationType
    );

    /**
     * 查询未读会话ID列表（按更新时间倒序）
     * @param record 查询条件（需要包含userId和humanCode等）
     * @return 未读会话ID列表
     */
    List<String> getUnreadConversationIdList(ChatMessageConversation record);

    int getGroupSessionListCountTotal(ChatMessageConversation record);

    List<ChatMessageConversation> getGroupSessionList(ChatMessageConversation record);

    int getUngroupedSessionListCountTotal(ChatMessageConversation record);

    List<ChatMessageConversation> getUngroupedSessionList(ChatMessageConversation record);

    List<ChatMessageConversation> getGroupAllSessionList(ChatMessageConversation record);

    int batchUpdateGroupId(ChatMessageConversation record);

    int batchDeleteByConversationIds(ChatMessageConversation record);

    int clearGroupIdByGroup(ChatMessageConversation record);

    /**
     * 批量会话（conversation_id 列表）涉及的不重复 group_id，用于细粒度缓存失效
     */
    List<Long> selectDistinctGroupIdsByConversationIds(ChatMessageConversation record);

    /**
     * 条件回填标题：仅当当前 title 仍等于 expectedTitle 且 status=1 时更新。
     *
     * @return 影响行数，1=成功，0=已被改名/删除/并发覆盖
     */
    int updateTitleIfMatch(@Param("conversationId") String conversationId,
                           @Param("expectedTitle") String expectedTitle,
                           @Param("newTitle") String newTitle);
}