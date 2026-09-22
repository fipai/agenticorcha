package com.fip.chatbot.digital.service;

import com.fip.chatbot.digital.domain.param.StatisticParam;
import com.fip.chatbot.digital.vo.QuestionModelCountVo;
import com.fip.chatbot.digital.vo.StatisticDayDetailVo;
import com.fip.chatbot.digital.vo.TokenMultiModelQuestionVo;
import com.fip.chatbot.digital.vo.TokenQuestionDetailVo;
import com.fip.chatbot.digital.vo.TokenUsageGroupVo;
import com.fip.common.entity.SysResult;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.List;

public interface HumanStatisticService {

    /**
     * 获取统计数据
     *
     * @param statisticParam
     * @return
     */
    SysResult<?> getTotalData(StatisticParam statisticParam);


    /**
     * 获取每日数据
     *
     * @param statisticParam
     * @return
     */
    List<StatisticDayDetailVo> getQeustionDayDetailList(StatisticParam statisticParam);

    /**
     * 获取每日数据
     *
     * @param statisticParam
     * @return
     */
    List<StatisticDayDetailVo> getTokenDayDetailList(StatisticParam statisticParam);

    List<TokenUsageGroupVo> getTokenModelSummaryList(StatisticParam statisticParam);

    List<TokenUsageGroupVo> getTokenChannelSummaryList(StatisticParam statisticParam);

    List<TokenUsageGroupVo> getTokenHumanRankingList(StatisticParam statisticParam);

    List<TokenUsageGroupVo> getTokenUserRankingList(StatisticParam statisticParam);

    List<StatisticDayDetailVo> getTokenStructureDayList(StatisticParam statisticParam);

    List<StatisticDayDetailVo> getTokenChannelDayList(StatisticParam statisticParam);

    List<QuestionModelCountVo> getQuestionModelCountDistribution(StatisticParam statisticParam);

    List<TokenMultiModelQuestionVo> getMultiModelQuestionList(StatisticParam statisticParam);

    List<TokenQuestionDetailVo> getTokenQuestionDetail(String questionId);

    void exportTokenStatistic(StatisticParam statisticParam, HttpServletResponse response) throws IOException;

}
