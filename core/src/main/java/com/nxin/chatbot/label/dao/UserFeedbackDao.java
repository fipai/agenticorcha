package com.nxin.chatbot.label.dao;


import com.nxin.chatbot.label.domain.UserFeedback;
import com.nxin.chatbot.label.dto.UserFeedbackDto;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface UserFeedbackDao {
    int deleteByPrimaryKey(Long id);

    int insert(UserFeedback record);

    int insertSelective(UserFeedback record);

    UserFeedback selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(UserFeedback record);

    int updateByPrimaryKey(UserFeedback record);


    /**
     * 查询总数
     * @param userFeedback
     * @return
     */
    int findTotalAmount(UserFeedback userFeedback);


    /**
     * 分页查询
     * @param userFeedback
     * @return
     */
    List<UserFeedback> findUserFeedbackPageList(UserFeedback userFeedback);


    /**
     * 批量插入
     * @param list
     * @return
     */
    int batchInsert(@Param("list") List<UserFeedback> list);


    /**
     * 查询反馈记录 (通过stage ListId)
     * @param stageListId
     * @return
     */
    List<UserFeedbackDto> findFeedbackByStageList(@Param("list") List<Long> stageListId);

    /**
     * 查询反馈记录(通过问题id list)
     * @param questionIdList
     * @return
     */
    List<UserFeedback> findFeedbackByQuestionList(@Param("list") List<String> questionIdList);
}