package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.nxin.chatbot.conversation.dao.ChatMessageReplyTimingDao;
import com.nxin.chatbot.conversation.dao.ChatMessageTokenDao;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import com.nxin.chatbot.digital.domain.param.ReplyTimingStatisticParam;
import com.nxin.chatbot.digital.service.ReplyTimingStatisticService;
import com.nxin.chatbot.digital.support.ReplyTimingChannelEnrichSupport;
import com.nxin.chatbot.digital.support.ReplyTimingPercentileSupport;
import com.nxin.chatbot.digital.support.ReplyTimingStatisticParamSupport;
import com.nxin.chatbot.digital.vo.ReplyTimingDayTrendVo;
import com.nxin.chatbot.digital.vo.ReplyTimingDetailVo;
import com.nxin.chatbot.digital.vo.ReplyTimingExportVo;
import com.nxin.chatbot.digital.vo.ReplyTimingGroupVo;
import com.nxin.chatbot.digital.vo.ReplyTimingMetricSampleVo;
import com.nxin.chatbot.digital.vo.ReplyTimingSummaryVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class ReplyTimingStatisticServiceImpl implements ReplyTimingStatisticService {

    private static final int MAX_EXPORT_ROWS = 10000;

    @Resource
    private ChatMessageReplyTimingDao chatMessageReplyTimingDao;
    @Resource
    private ChatMessageHistoryDao chatMessageHistoryDao;
    @Resource
    private ChatMessageTokenDao chatMessageTokenDao;

    @Override
    public SysResult<?> getSummary(ReplyTimingStatisticParam param) {
        ReplyTimingStatisticParam normalized = ReplyTimingStatisticParamSupport.normalize(param);
        ReplyTimingSummaryVo summary = chatMessageReplyTimingDao.selectSummary(normalized);
        if (summary == null) {
            summary = new ReplyTimingSummaryVo();
            summary.setRequestCount(0L);
            summary.setSuccessRate(0D);
        }
        enrichPercentiles(summary, normalized);
        return SysResult.success(summary);
    }

    private void enrichPercentiles(ReplyTimingSummaryVo summary, ReplyTimingStatisticParam param) {
        if (summary.getRequestCount() == null || summary.getRequestCount() <= 0) {
            summary.setP95TotalMs(null);
            summary.setP95FirstWaitMs(null);
            summary.setP95PreChannelMs(null);
            return;
        }
        List<Integer> totalSamples = chatMessageReplyTimingDao.selectTotalMsSamples(param);
        List<Integer> firstWaitSamples = chatMessageReplyTimingDao.selectFirstWaitMsSamples(param);
        List<Integer> preChannelSamples = chatMessageReplyTimingDao.selectPreChannelMsSamples(param);
        summary.setP95TotalMs(ReplyTimingPercentileSupport.percentileMs(totalSamples, 0.95));
        summary.setP95FirstWaitMs(ReplyTimingPercentileSupport.percentileMs(firstWaitSamples, 0.95));
        summary.setP95PreChannelMs(ReplyTimingPercentileSupport.percentileMs(preChannelSamples, 0.95));
    }

    @Override
    public List<ReplyTimingDayTrendVo> getDayTrendList(ReplyTimingStatisticParam param) {
        ReplyTimingStatisticParam normalized = ReplyTimingStatisticParamSupport.normalize(param);
        List<ReplyTimingDayTrendVo> list = chatMessageReplyTimingDao.selectDayTrendList(normalized);
        enrichDayTrendP95(list, chatMessageReplyTimingDao.selectDayTotalMsSamples(normalized));
        return list;
    }

    @Override
    public List<ReplyTimingGroupVo> getEntrySummaryList(ReplyTimingStatisticParam param) {
        ReplyTimingStatisticParam normalized = ReplyTimingStatisticParamSupport.normalize(param);
        List<ReplyTimingGroupVo> list = chatMessageReplyTimingDao.selectEntrySummaryList(normalized);
        enrichGroupP95(list, ReplyTimingPercentileSupport.p95ByGroupKey(
                chatMessageReplyTimingDao.selectEntryTotalMsSamples(normalized)));
        return withSharePercent(list);
    }

    @Override
    public List<ReplyTimingGroupVo> getChannelSummaryList(ReplyTimingStatisticParam param) {
        ReplyTimingStatisticParam normalized = ReplyTimingStatisticParamSupport.normalize(param);
        List<ReplyTimingGroupVo> list = chatMessageReplyTimingDao.selectChannelSummaryList(normalized);
        enrichGroupP95(list, ReplyTimingPercentileSupport.p95ByGroupKey(
                chatMessageReplyTimingDao.selectChannelTotalMsSamples(normalized)));
        return withSharePercent(list);
    }

    @Override
    public SysResult<?> getSlowList(ReplyTimingStatisticParam param) {
        ReplyTimingStatisticParam normalized = ReplyTimingStatisticParamSupport.normalize(param);
        long total = chatMessageReplyTimingDao.countSlowList(normalized);
        List<ReplyTimingDetailVo> list = chatMessageReplyTimingDao.selectSlowList(normalized);
        enrichSlowListDetails(list);
        Map<String, Object> page = new HashMap<>(4);
        page.put("total", total);
        page.put("list", list);
        page.put("pageNum", param != null ? param.getPageIndex() : 1);
        page.put("pageSize", normalized.getPageSize());
        return SysResult.success(page);
    }

    @Override
    public ReplyTimingDetailVo getDetail(String questionId) {
        ReplyTimingDetailVo detail = chatMessageReplyTimingDao.selectDetailByQuestionId(questionId);
        if (detail != null) {
            enrichSlowListDetails(List.of(detail));
        }
        return detail;
    }

    @Override
    public List<ReplyTimingExportVo> exportSlowList(ReplyTimingStatisticParam param) {
        ReplyTimingStatisticParam normalized = ReplyTimingStatisticParamSupport.normalize(param);
        normalized.setPageNum(0);
        normalized.setPageSize(MAX_EXPORT_ROWS);
        List<ReplyTimingDetailVo> list = chatMessageReplyTimingDao.selectSlowList(normalized);
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        enrichSlowListDetails(list);
        return list.stream().map(ReplyTimingExportVo::from).toList();
    }

    private void enrichSlowListDetails(List<ReplyTimingDetailVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<String> questionIds = list.stream()
                .filter(ReplyTimingChannelEnrichSupport::needsChannelEnrich)
                .map(ReplyTimingDetailVo::getQuestionId)
                .distinct()
                .toList();
        if (questionIds.isEmpty()) {
            return;
        }
        Map<String, ChatMessageToken> tokenByQuestionId = chatMessageTokenDao.selectDetailByQuestionIdList(questionIds)
                .stream()
                .collect(Collectors.toMap(ChatMessageToken::getQuestionId, Function.identity(), (a, b) -> a));
        for (ReplyTimingDetailVo vo : list) {
            if (!ReplyTimingChannelEnrichSupport.needsChannelEnrich(vo)) {
                continue;
            }
            ChatMessageHistory history = chatMessageHistoryDao.selectBYQuestionId(vo.getQuestionId());
            ReplyTimingChannelEnrichSupport.enrichDetail(vo, history, tokenByQuestionId.get(vo.getQuestionId()));
        }
    }

    private static void enrichDayTrendP95(List<ReplyTimingDayTrendVo> list, List<ReplyTimingMetricSampleVo> samples) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Map<String, Integer> p95ByDay = ReplyTimingPercentileSupport.p95ByStatDate(samples);
        for (ReplyTimingDayTrendVo vo : list) {
            vo.setP95TotalMs(p95ByDay.get(ReplyTimingPercentileSupport.formatDay(vo.getDate())));
        }
    }

    private static void enrichGroupP95(List<ReplyTimingGroupVo> list, Map<String, Integer> p95ByGroup) {
        if (list == null || list.isEmpty()) {
            return;
        }
        for (ReplyTimingGroupVo vo : list) {
            vo.setP95TotalMs(p95ByGroup.get(vo.getGroupKey()));
        }
    }

    private static List<ReplyTimingGroupVo> withSharePercent(List<ReplyTimingGroupVo> list) {
        if (list == null || list.isEmpty()) {
            return list;
        }
        long total = list.stream().mapToLong(v -> v.getRequestCount() != null ? v.getRequestCount() : 0L).sum();
        if (total <= 0) {
            return list;
        }
        for (ReplyTimingGroupVo vo : list) {
            long count = vo.getRequestCount() != null ? vo.getRequestCount() : 0L;
            vo.setSharePercent(Math.round(count * 10000.0 / total) / 100.0);
        }
        return list;
    }
}
