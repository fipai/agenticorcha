package com.fip.chatbot.conversation.dao;

import com.fip.chatbot.conversation.domain.ChatMessageReplyTiming;
import com.fip.chatbot.digital.domain.param.ReplyTimingStatisticParam;
import com.fip.chatbot.digital.vo.ReplyTimingDayTrendVo;
import com.fip.chatbot.digital.vo.ReplyTimingDetailVo;
import com.fip.chatbot.digital.vo.ReplyTimingGroupVo;
import com.fip.chatbot.digital.vo.ReplyTimingMetricSampleVo;
import com.fip.chatbot.digital.vo.ReplyTimingSummaryVo;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ChatMessageReplyTimingDao {

    ChatMessageReplyTiming selectByQuestionId(@Param("questionId") String questionId);

    int upsert(ChatMessageReplyTiming record);

    ReplyTimingSummaryVo selectSummary(ReplyTimingStatisticParam param);

    List<ReplyTimingDayTrendVo> selectDayTrendList(ReplyTimingStatisticParam param);

    List<ReplyTimingGroupVo> selectEntrySummaryList(ReplyTimingStatisticParam param);

    List<ReplyTimingGroupVo> selectChannelSummaryList(ReplyTimingStatisticParam param);

    List<ReplyTimingDetailVo> selectSlowList(ReplyTimingStatisticParam param);

    long countSlowList(ReplyTimingStatisticParam param);

    ReplyTimingDetailVo selectDetailByQuestionId(@Param("questionId") String questionId);

    List<ChatMessageReplyTiming> selectByQuestionIdList(@Param("list") List<String> questionIdList);

    List<Integer> selectTotalMsSamples(ReplyTimingStatisticParam param);

    List<Integer> selectFirstWaitMsSamples(ReplyTimingStatisticParam param);

    List<Integer> selectPreChannelMsSamples(ReplyTimingStatisticParam param);

    List<ReplyTimingMetricSampleVo> selectEntryTotalMsSamples(ReplyTimingStatisticParam param);

    List<ReplyTimingMetricSampleVo> selectChannelTotalMsSamples(ReplyTimingStatisticParam param);

    List<ReplyTimingMetricSampleVo> selectDayTotalMsSamples(ReplyTimingStatisticParam param);
}
