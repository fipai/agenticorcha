package com.fip.chatbot.llm.dao;


import com.fip.chatbot.digital.domain.StageHistoryParam;
import com.fip.chatbot.llm.domain.ChatStageList;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

public interface ChatStageListDao {
    int deleteByPrimaryKey(Long id);

    int insert(ChatStageList record);

    int insertSelective(ChatStageList record);

    ChatStageList selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(ChatStageList record);

    int updateByPrimaryKey(ChatStageList record);

    /**
     * 查询最近
     * @param chatStageList
     * @return
     */
    ChatStageList selectNearest(ChatStageList  chatStageList);


    int queryTotal(StageHistoryParam stageHistoryParam);


    /***
     * 分页查询
     * @param stageHistoryParam
     * @return
     */
    List<ChatStageList> queryPageList(StageHistoryParam stageHistoryParam);


    List<Long> selectIdListByTimeWithLimit(@Param("deadline") Date time);



}