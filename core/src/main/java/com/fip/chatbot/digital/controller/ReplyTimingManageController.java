package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.utils.ExcelUtils;
import com.nxin.chatbot.digital.domain.param.ReplyTimingStatisticParam;
import com.nxin.chatbot.digital.service.ReplyTimingStatisticService;
import com.nxin.chatbot.digital.vo.ReplyTimingExportVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端：问答请求耗时分析（权限 human:reply-timing:list / export 由前端与网关控制）。
 */
@RestController
@RequestMapping("/api/manage/v1/reply-timing")
@Slf4j
public class ReplyTimingManageController extends BaseController {

    @Resource
    private ReplyTimingStatisticService replyTimingStatisticService;

    @PostMapping("/summary")
    public SysResult<?> summary(@RequestBody ReplyTimingStatisticParam param) {
        log.info("用户【{}】查询耗时 summary：{}", getLoginUserBoId(), param);
        return replyTimingStatisticService.getSummary(param);
    }

    @PostMapping("/dayTrendList")
    public SysResult<?> dayTrendList(@RequestBody ReplyTimingStatisticParam param) {
        return SysResult.success(replyTimingStatisticService.getDayTrendList(param));
    }

    @PostMapping("/entrySummaryList")
    public SysResult<?> entrySummaryList(@RequestBody ReplyTimingStatisticParam param) {
        return SysResult.success(replyTimingStatisticService.getEntrySummaryList(param));
    }

    @PostMapping("/channelSummaryList")
    public SysResult<?> channelSummaryList(@RequestBody ReplyTimingStatisticParam param) {
        return SysResult.success(replyTimingStatisticService.getChannelSummaryList(param));
    }

    @PostMapping("/slowList")
    public SysResult<?> slowList(@RequestBody ReplyTimingStatisticParam param) {
        return replyTimingStatisticService.getSlowList(param);
    }

    @GetMapping("/detail")
    public SysResult<?> detail(@RequestParam("questionId") String questionId) {
        return SysResult.success(replyTimingStatisticService.getDetail(questionId));
    }

    @GetMapping("/slowList/export")
    public void exportSlowList(ReplyTimingStatisticParam param, HttpServletResponse response) throws IOException {
        log.info("用户【{}】导出耗时 slowList：{}", getLoginUserBoId(), param);
        List<ReplyTimingExportVo> list = replyTimingStatisticService.exportSlowList(param);
        String title = "问答耗时明细";
        ExcelUtils.exportExcel(list, title, title, ReplyTimingExportVo.class, title + System.currentTimeMillis(), response);
    }
}
