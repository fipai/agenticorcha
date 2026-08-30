package com.nxin.chatbot.conversation.dao;

import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import com.nxin.chatbot.digital.domain.param.StatisticParam;
import com.nxin.chatbot.digital.vo.QuestionModelCountVo;
import com.nxin.chatbot.digital.vo.StatisticDayDetailVo;
import com.nxin.chatbot.digital.vo.StatisticTotalVo;
import com.nxin.chatbot.digital.vo.TokenMultiModelQuestionVo;
import com.nxin.chatbot.digital.vo.TokenUsageGroupVo;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public interface ChatMessageTokenDao {
    int deleteByPrimaryKey(Long id);

    int insert(ChatMessageToken record);

    int insertSelective(ChatMessageToken record);

    ChatMessageToken selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(ChatMessageToken record);

    int updateByPrimaryKey(ChatMessageToken record);



    /**
     * 每日数据统计
     * @param param
     * @return
     */
    List<StatisticDayDetailVo> selectTokenDayDetailList(StatisticParam param);

    /**
     * 通过问题id查询token消耗量
     * @param questionIdList
     * @return
     */
    List<ChatMessageToken> selectDetailByQuestionIdList(@Param("list") List<String> questionIdList);


    /**
     * 查询token消耗根据问题id
     * @param questionIdList
     * @return
     */
    @MapKey("questionId")
    Map<String, StatisticDayDetailVo> selectTokenNumByQuestionIdList(@Param("list") List<String> questionIdList);

    ChatMessageToken selectByQuestionIdAndModelName(@Param("questionId") String questionId,
                                                    @Param("modelName") String modelName);

    Long sumTokenNumByQuestionId(@Param("questionId") String questionId);

    StatisticTotalVo selectTokenUsageTotal(StatisticParam param);

    List<TokenUsageGroupVo> selectTokenModelSummaryList(StatisticParam param);

    List<TokenUsageGroupVo> selectTokenChannelSummaryList(StatisticParam param);

    List<TokenUsageGroupVo> selectTokenHumanRankingList(StatisticParam param);

    List<TokenUsageGroupVo> selectTokenUserRankingList(StatisticParam param);

    List<StatisticDayDetailVo> selectTokenStructureDayList(StatisticParam param);

    List<StatisticDayDetailVo> selectTokenChannelDayList(StatisticParam param);

    List<QuestionModelCountVo> selectQuestionModelCountDistribution(StatisticParam param);

    List<TokenMultiModelQuestionVo> selectMultiModelQuestionList(StatisticParam param);
}