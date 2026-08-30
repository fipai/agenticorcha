package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.nxin.chatbot.conversation.dao.ChatMessageTokenDao;
import com.nxin.chatbot.digital.domain.param.StatisticParam;
import com.nxin.chatbot.digital.service.HumanStatisticService;
import com.nxin.chatbot.digital.support.StatisticParamSupport;
import com.nxin.chatbot.digital.support.TokenUsageStatisticSupport;
import com.nxin.chatbot.digital.vo.QuestionModelCountVo;
import com.nxin.chatbot.digital.vo.StatisticDayDetailVo;
import com.nxin.chatbot.digital.vo.StatisticTotalVo;
import com.nxin.chatbot.digital.vo.TokenMultiModelQuestionVo;
import com.nxin.chatbot.digital.vo.TokenQuestionDetailVo;
import com.nxin.chatbot.digital.vo.TokenUsageGroupVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class HumanStatisticServiceImpl implements HumanStatisticService {

    @Resource
    private ChatMessageHistoryDao chatMessageHistoryDao;
    @Resource
    private ChatMessageTokenDao chatMessageTokenDao;

    @Override
    public SysResult<?> getTotalData(StatisticParam statisticParam) {
        StatisticParam param = StatisticParamSupport.normalize(statisticParam);
        StatisticTotalVo historyTotal = chatMessageHistoryDao.selectTotalCount(param);
        if (historyTotal == null) {
            historyTotal = new StatisticTotalVo();
        }
        StatisticTotalVo tokenTotal = chatMessageTokenDao.selectTokenUsageTotal(param);
        if (tokenTotal != null) {
            historyTotal.setTokenTotalCount(tokenTotal.getTokenTotalCount());
            historyTotal.setInputTokenTotalCount(tokenTotal.getInputTokenTotalCount());
            historyTotal.setOutputTokenTotalCount(tokenTotal.getOutputTokenTotalCount());
            historyTotal.setCacheHitTokenTotalCount(tokenTotal.getCacheHitTokenTotalCount());
            historyTotal.setCacheMissTokenTotalCount(tokenTotal.getCacheMissTokenTotalCount());
        }
        TokenUsageStatisticSupport.applyCacheQuestionAverages(historyTotal);
        return SysResult.success(historyTotal);
    }

    @Override
    public List<StatisticDayDetailVo> getQeustionDayDetailList(StatisticParam statisticParam) {
        StatisticParam param = StatisticParamSupport.normalize(statisticParam);
        return chatMessageHistoryDao.selectDayDetailList(param);
    }

    @Override
    public List<StatisticDayDetailVo> getTokenDayDetailList(StatisticParam statisticParam) {
        StatisticParam param = StatisticParamSupport.normalize(statisticParam);
        List<StatisticDayDetailVo> statisticDayDetailVos = chatMessageTokenDao.selectTokenDayDetailList(param);
        if (!CollectionUtils.isEmpty(statisticDayDetailVos)) {
            Map<Date, List<StatisticDayDetailVo>> collect = statisticDayDetailVos.stream()
                    .collect(Collectors.groupingBy(StatisticDayDetailVo::getDate));
            collect.forEach((date, statisticDayDetailVoList) -> {
                StatisticDayDetailVo statisticDayDetailVo = new StatisticDayDetailVo();
                statisticDayDetailVo.setDate(date);
                statisticDayDetailVo.setModelName("总计");
                statisticDayDetailVo.setTokenCount(
                        statisticDayDetailVoList.stream().mapToLong(StatisticDayDetailVo::getTokenCount).sum());
                statisticDayDetailVo.setInputTokenCount(statisticDayDetailVoList.stream()
                        .mapToLong(StatisticDayDetailVo::getInputTokenCount).sum());
                statisticDayDetailVo.setOutputTokenCount(statisticDayDetailVoList.stream()
                        .mapToLong(StatisticDayDetailVo::getOutputTokenCount).sum());
                statisticDayDetailVo.setCacheHitTokenCount(statisticDayDetailVoList.stream()
                        .mapToLong(StatisticDayDetailVo::getCacheHitTokenCount).sum());
                statisticDayDetailVos.add(statisticDayDetailVo);
            });
        }
        return statisticDayDetailVos;
    }

    @Override
    public List<TokenUsageGroupVo> getTokenModelSummaryList(StatisticParam statisticParam) {
        StatisticParam param = StatisticParamSupport.normalize(statisticParam);
        return TokenUsageStatisticSupport.withCacheHitRatePercent(
                TokenUsageStatisticSupport.withSharePercent(chatMessageTokenDao.selectTokenModelSummaryList(param)));
    }

    @Override
    public List<TokenUsageGroupVo> getTokenChannelSummaryList(StatisticParam statisticParam) {
        StatisticParam param = StatisticParamSupport.normalize(statisticParam);
        return TokenUsageStatisticSupport.withCacheHitRatePercent(
                TokenUsageStatisticSupport.withSharePercent(chatMessageTokenDao.selectTokenChannelSummaryList(param)));
    }

    @Override
    public List<TokenUsageGroupVo> getTokenHumanRankingList(StatisticParam statisticParam) {
        StatisticParam param = TokenUsageStatisticSupport.normalizeRankLimit(statisticParam);
        return TokenUsageStatisticSupport.withCacheHitRatePercent(
                TokenUsageStatisticSupport.withSharePercent(chatMessageTokenDao.selectTokenHumanRankingList(param)));
    }

    @Override
    public List<TokenUsageGroupVo> getTokenUserRankingList(StatisticParam statisticParam) {
        StatisticParam param = TokenUsageStatisticSupport.normalizeRankLimit(statisticParam);
        return TokenUsageStatisticSupport.withCacheHitRatePercent(
                TokenUsageStatisticSupport.withSharePercent(chatMessageTokenDao.selectTokenUserRankingList(param)));
    }

    @Override
    public List<StatisticDayDetailVo> getTokenStructureDayList(StatisticParam statisticParam) {
        StatisticParam param = StatisticParamSupport.normalize(statisticParam);
        return chatMessageTokenDao.selectTokenStructureDayList(param);
    }

    @Override
    public List<StatisticDayDetailVo> getTokenChannelDayList(StatisticParam statisticParam) {
        StatisticParam param = StatisticParamSupport.normalize(statisticParam);
        return chatMessageTokenDao.selectTokenChannelDayList(param);
    }

    @Override
    public List<QuestionModelCountVo> getQuestionModelCountDistribution(StatisticParam statisticParam) {
        StatisticParam param = StatisticParamSupport.normalize(statisticParam);
        return TokenUsageStatisticSupport.bucketQuestionModelCounts(
                chatMessageTokenDao.selectQuestionModelCountDistribution(param));
    }

    @Override
    public List<TokenMultiModelQuestionVo> getMultiModelQuestionList(StatisticParam statisticParam) {
        StatisticParam param = TokenUsageStatisticSupport.normalizeRankLimit(statisticParam);
        return chatMessageTokenDao.selectMultiModelQuestionList(param);
    }

    @Override
    public List<TokenQuestionDetailVo> getTokenQuestionDetail(String questionId) {
        if (StringUtils.isBlank(questionId)) {
            return List.of();
        }
        return chatMessageTokenDao.selectDetailByQuestionIdList(List.of(questionId.trim())).stream()
                .map(TokenQuestionDetailVo::from)
                .toList();
    }

    @Override
    public void exportTokenStatistic(StatisticParam statisticParam, HttpServletResponse response) throws IOException {
        StatisticParam param = StatisticParamSupport.normalize(statisticParam);
        String filename = "token-statistic-" + new SimpleDateFormat("yyyyMMddHHmmss").format(new Date()) + ".csv";
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition",
                "attachment;filename=" + URLEncoder.encode(filename, StandardCharsets.UTF_8));

        SysResult<?> totalResult = getTotalData(param);
        StatisticTotalVo total = resolveTotalVo(totalResult);
        List<StatisticDayDetailVo> structureDays = chatMessageTokenDao.selectTokenStructureDayList(param);
        List<TokenUsageGroupVo> models = TokenUsageStatisticSupport.withSharePercent(
                chatMessageTokenDao.selectTokenModelSummaryList(param));
        List<TokenUsageGroupVo> channels = TokenUsageStatisticSupport.withSharePercent(
                chatMessageTokenDao.selectTokenChannelSummaryList(param));
        List<QuestionModelCountVo> modelDist = getQuestionModelCountDistribution(param);

        try (PrintWriter writer = response.getWriter()) {
            writer.write('\ufeff');
            writer.println("【汇总】");
            writer.println("问答数,用户数,会话数,活跃数字人数,Token总量,输入Token,输出Token,缓存命中,缓存未命中,单问平均缓存命中,单问平均缓存未命中");
            writer.printf("%d,%d,%d,%d,%d,%d,%d,%d,%d,%s,%s%n",
                    total.getQuestionTotalCount(),
                    total.getUserTotalCount(),
                    total.getConversationTotalCount(),
                    total.getHumanTotalCount(),
                    total.getTokenTotalCount(),
                    total.getInputTokenTotalCount(),
                    total.getOutputTokenTotalCount(),
                    total.getCacheHitTokenTotalCount(),
                    total.getCacheMissTokenTotalCount(),
                    formatExportNumber(total.getAvgCacheHitTokenPerQuestion()),
                    formatExportNumber(total.getAvgCacheMissTokenPerQuestion()));

            writer.println();
            writer.println("【Token结构日明细】");
            writer.println("日期,Token总量,输入,输出,缓存命中,缓存未命中");
            for (StatisticDayDetailVo row : structureDays) {
                writer.printf("%s,%d,%d,%d,%d,%d%n",
                        formatExportDate(row.getDate()),
                        row.getTokenCount(),
                        row.getInputTokenCount(),
                        row.getOutputTokenCount(),
                        row.getCacheHitTokenCount(),
                        row.getCacheMissTokenCount());
            }

            writer.println();
            writer.println("【模型构成】");
            writer.println("模型,Token总量,输入,输出,缓存命中,缓存未命中,缓存写入,占比%");
            for (TokenUsageGroupVo row : models) {
                writer.printf("%s,%d,%d,%d,%d,%d,%d,%s%n",
                        csvEscape(row.getModelName()),
                        row.getTokenCount(),
                        row.getInputTokenCount(),
                        row.getOutputTokenCount(),
                        row.getCacheHitTokenCount(),
                        row.getCacheMissTokenCount(),
                        row.getCacheWriteTokenCount(),
                        row.getSharePercent());
            }

            writer.println();
            writer.println("【通道构成】");
            writer.println("通道,Token总量,输入,输出,缓存命中,缓存未命中,缓存写入,占比%");
            for (TokenUsageGroupVo row : channels) {
                writer.printf("%s,%d,%d,%d,%d,%d,%d,%s%n",
                        csvEscape(row.getChannelSource()),
                        row.getTokenCount(),
                        row.getInputTokenCount(),
                        row.getOutputTokenCount(),
                        row.getCacheHitTokenCount(),
                        row.getCacheMissTokenCount(),
                        row.getCacheWriteTokenCount(),
                        row.getSharePercent());
            }

            writer.println();
            writer.println("【多模型单问分布】");
            writer.println("模型数,问题数,占比%");
            for (QuestionModelCountVo row : modelDist) {
                writer.printf("%s,%d,%s%n",
                        csvEscape(row.getModelCountLabel()),
                        row.getQuestionCount(),
                        row.getSharePercent());
            }
        }
    }

    private static StatisticTotalVo resolveTotalVo(SysResult<?> totalResult) {
        if (totalResult != null && totalResult.getData() instanceof StatisticTotalVo vo) {
            return vo;
        }
        return new StatisticTotalVo();
    }

    private static String formatExportDate(Date date) {
        if (date == null) {
            return "";
        }
        return new SimpleDateFormat("yyyy-MM-dd").format(date);
    }

    private static String formatExportNumber(Long value) {
        if (value == null) {
            return "";
        }
        return String.valueOf(value);
    }

    private static String csvEscape(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
