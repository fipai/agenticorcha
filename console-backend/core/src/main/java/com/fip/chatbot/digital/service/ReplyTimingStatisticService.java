package com.fip.chatbot.digital.service;

import com.fip.chatbot.digital.domain.param.ReplyTimingStatisticParam;
import com.fip.chatbot.digital.vo.ReplyTimingDayTrendVo;
import com.fip.chatbot.digital.vo.ReplyTimingDetailVo;
import com.fip.chatbot.digital.vo.ReplyTimingGroupVo;
import com.fip.chatbot.digital.vo.ReplyTimingExportVo;
import com.fip.common.entity.SysResult;
import java.util.List;

public interface ReplyTimingStatisticService {

    SysResult<?> getSummary(ReplyTimingStatisticParam param);

    List<ReplyTimingDayTrendVo> getDayTrendList(ReplyTimingStatisticParam param);

    List<ReplyTimingGroupVo> getEntrySummaryList(ReplyTimingStatisticParam param);

    List<ReplyTimingGroupVo> getChannelSummaryList(ReplyTimingStatisticParam param);

    SysResult<?> getSlowList(ReplyTimingStatisticParam param);

    ReplyTimingDetailVo getDetail(String questionId);

    List<ReplyTimingExportVo> exportSlowList(ReplyTimingStatisticParam param);
}
