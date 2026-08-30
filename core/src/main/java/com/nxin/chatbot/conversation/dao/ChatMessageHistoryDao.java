package com.nxin.chatbot.conversation.dao;

import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.digital.domain.param.StatisticParam;
import com.nxin.chatbot.digital.vo.StatisticDayDetailVo;
import com.nxin.chatbot.digital.vo.StatisticTotalVo;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public interface ChatMessageHistoryDao {
    int deleteByPrimaryKey(Long id);

    int insert(ChatMessageHistory record);

    int insertSelective(ChatMessageHistory record);

    ChatMessageHistory selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(ChatMessageHistory record);

    int updateByPrimaryKey(ChatMessageHistory record);

    int getConversationQuestionCount(String conversationId);

    ChatMessageHistory selectBYQuestionId(String questionId);

    /**
     * 统计会话消息总条数（不受 historyId 游标影响）。
     */
    int getPortalChatSessionMessageListByConversationIdCountTotal(ChatMessageConversation record);

    /**
     * 分页查询会话消息；按 id 倒序，historyId 非空时附加 id &lt; 游标条件。
     */
    List<ChatMessageHistory> getPortalChatSessionMessageListByConversationId(ChatMessageConversation record);


    /**
     * 查询总数
     * @param param
     * @return
     */
    StatisticTotalVo selectTotalCount(StatisticParam param);


    /**
     * 每日数据统计
     * @param param
     * @return
     */
    List<StatisticDayDetailVo> selectDayDetailList(StatisticParam param);


    /***
     * 通过问题id查询token消耗量
     * @param conversationIdList
     * @return
     */
    @MapKey("conversationId")
    Map<String, ChatMessageHistory> queryTokenNumByConversationIdLIst(@Param("list") List<String> conversationIdList);

    /**
     * 统计会话中未读的数字人回复数量
     * @param conversationId 会话ID
     * @return 未读数量
     */
    int countUnreadHumanMessages(@Param("conversationId") String conversationId);

    /**
     * 批量更新会话中未读记录为已读
     * @param conversationId 会话ID
     * @param readTime 阅读时间
     * @return 更新的记录数
     */
    int batchUpdateUnreadToRead(@Param("conversationId") String conversationId, @Param("readTime") java.util.Date readTime);

    /**
     * 查询会话内全部聊天记录（按 id 倒序，新→旧）。
     */
    List<ChatMessageHistory> selectAllByConversationId(@Param("conversationId") String conversationId);

    /**
     * 查询会话中最后一个问题的记录（根据position，position越大越新）
     * @param conversationId 会话ID
     * @return 最后一个问题的聊天记录
     */
    ChatMessageHistory selectLastByConversationId(@Param("conversationId") String conversationId);

    /**
     * 按 id 倒序查询会话最近聊天记录（最多 {@code maxRows} 条，可排除指定 questionId）。
     */
    List<ChatMessageHistory> selectRecentByConversationIdDesc(
            @Param("conversationId") String conversationId,
            @Param("excludeQuestionId") String excludeQuestionId,
            @Param("maxRows") int maxRows);

    /**
     * 按问题 id 更新 token 汇总
     */
    int updateTokenNumByQuestionId(ChatMessageHistory record);
}
