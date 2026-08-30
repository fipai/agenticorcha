package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.param.StatisticParam;
import com.nxin.chatbot.digital.service.HumanStatisticService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;


/**
 * 管理: 统计接口
 *
 * @author 文永远
 * @date 2025/03/27 19:49:03
 **/
@RestController
@RequestMapping("/api/manage/v1/statistic/")
public class StatisticManageController extends BaseController {
    private static final Logger logger = LoggerFactory.getLogger(StatisticManageController.class);
    @Resource
    private HumanStatisticService humanStatisticService;

    /**
     * 查询总数据
     *
     * @param request
     * @param statisticParam
     * @return
     */
    @PostMapping("totalData")
    public SysResult<?> getTotalData(HttpServletRequest request, @RequestBody StatisticParam statisticParam) {
        return humanStatisticService.getTotalData(statisticParam);
    }

    /**
     * 查询总数据
     *
     * @param request
     * @param statisticParam
     * @return
     */
    @PostMapping("question/dayDetailList")
    public SysResult<?> getQuestionDayDetailList(HttpServletRequest request, @RequestBody StatisticParam statisticParam) {
        return SysResult.success(humanStatisticService.getQeustionDayDetailList(statisticParam));
    }

    /**
     * 查询token明细
     *
     * @param request
     * @param statisticParam
     * @return
     */
    @PostMapping("token/dayDetailList")
    public SysResult<?> getTokenDayDetailList(HttpServletRequest request, @RequestBody StatisticParam statisticParam) {
        return SysResult.success(humanStatisticService.getTokenDayDetailList(statisticParam));
    }

    @PostMapping("token/modelSummaryList")
    public SysResult<?> getTokenModelSummaryList(HttpServletRequest request, @RequestBody StatisticParam statisticParam) {
        return SysResult.success(humanStatisticService.getTokenModelSummaryList(statisticParam));
    }

    @PostMapping("token/channelSummaryList")
    public SysResult<?> getTokenChannelSummaryList(HttpServletRequest request, @RequestBody StatisticParam statisticParam) {
        return SysResult.success(humanStatisticService.getTokenChannelSummaryList(statisticParam));
    }

    @PostMapping("token/humanRankingList")
    public SysResult<?> getTokenHumanRankingList(HttpServletRequest request, @RequestBody StatisticParam statisticParam) {
        return SysResult.success(humanStatisticService.getTokenHumanRankingList(statisticParam));
    }

    @PostMapping("token/userRankingList")
    public SysResult<?> getTokenUserRankingList(HttpServletRequest request, @RequestBody StatisticParam statisticParam) {
        return SysResult.success(humanStatisticService.getTokenUserRankingList(statisticParam));
    }

    @PostMapping("token/structureDayList")
    public SysResult<?> getTokenStructureDayList(HttpServletRequest request, @RequestBody StatisticParam statisticParam) {
        return SysResult.success(humanStatisticService.getTokenStructureDayList(statisticParam));
    }

    @PostMapping("token/channelDayList")
    public SysResult<?> getTokenChannelDayList(HttpServletRequest request, @RequestBody StatisticParam statisticParam) {
        return SysResult.success(humanStatisticService.getTokenChannelDayList(statisticParam));
    }

    @PostMapping("token/questionModelCountDistribution")
    public SysResult<?> getQuestionModelCountDistribution(HttpServletRequest request, @RequestBody StatisticParam statisticParam) {
        return SysResult.success(humanStatisticService.getQuestionModelCountDistribution(statisticParam));
    }

    @PostMapping("token/multiModelQuestionList")
    public SysResult<?> getMultiModelQuestionList(HttpServletRequest request, @RequestBody StatisticParam statisticParam) {
        return SysResult.success(humanStatisticService.getMultiModelQuestionList(statisticParam));
    }

    @GetMapping("token/questionDetail")
    public SysResult<?> getTokenQuestionDetail(@RequestParam("questionId") String questionId) {
        return SysResult.success(humanStatisticService.getTokenQuestionDetail(questionId));
    }

    @GetMapping("token/export")
    public void exportTokenStatistic(StatisticParam statisticParam, HttpServletResponse response) throws IOException {
        logger.info("导出 Token 统计：{}", statisticParam);
        humanStatisticService.exportTokenStatistic(statisticParam, response);
    }

}
