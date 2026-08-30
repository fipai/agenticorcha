package com.nxin.chatbot.digital.service;

import com.nxin.chatbot.digital.domain.param.ReplyTimingStatisticParam;
import com.nxin.chatbot.digital.vo.ReplyTimingDayTrendVo;
import com.nxin.chatbot.digital.vo.ReplyTimingDetailVo;
import com.nxin.chatbot.digital.vo.ReplyTimingGroupVo;
import com.nxin.chatbot.digital.vo.ReplyTimingExportVo;
import com.nxin.common.entity.SysResult;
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
