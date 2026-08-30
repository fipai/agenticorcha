package com.nxin.chatbot.llm.dao;

import com.nxin.chatbot.conversation.dto.ChatMessageTokenDto;
import com.nxin.chatbot.llm.domain.ChatStageDetail;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

public interface ChatStageDetailDao {
    int deleteByPrimaryKey(Long id);

    int insert(ChatStageDetail record);

    int insertSelective(ChatStageDetail record);

    ChatStageDetail selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(ChatStageDetail record);

    int updateByPrimaryKey(ChatStageDetail record);


    /**
     * 批量插入
     * @param list
     * @return
     */
    int batchInsert(@Param("list") List<ChatStageDetail> list);



    /***
     * 根据list id查询
     * @param listId
     * @return
     */
    List<ChatStageDetail> queryListByListId(@Param("listId") Long listId);


    /***
     * 通过问题id查询回复
     * @param questionIdList
     * @return
     */
    @MapKey("questionId")
    Map<String,ChatStageDetail> queryReplyListByQuestionIdLIst(@Param("list") List<String> questionIdList);

    /**
     * 通过listId查询回复和问题
     * @param listId
     * @return
     */
    List<ChatStageDetail> queryQuestionAndReply(@Param("list") List<Long> listId);



    /**
     * 通过ListId删除
     * @param listId
     * @return
     */
    int deleteByListId(@Param("listId")Long listId);


    @MapKey("listId")
    Map<Long,ChatStageDetail> queryListHumanNameStr(@Param("list")List<Long> idList);


    /**
     * 通过listId查询token
     * @param listId
     * @return
     */
    @MapKey("stageListId")
    Map<Long, ChatMessageTokenDto> queryTokenNumByListIdList(@Param("list") List<Long> listId);


    /**
     * 通过questionId查询token
     * @param listId
     * @return
     */
    @MapKey("questionId")
    Map<Long, ChatMessageTokenDto> queryTokenNumByQuestionIdList(@Param("list") List<Long> listId);


}