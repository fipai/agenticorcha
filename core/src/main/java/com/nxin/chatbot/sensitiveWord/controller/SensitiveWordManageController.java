package com.nxin.chatbot.sensitiveWord.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.sensitiveWord.domain.param.SensitiveWordStatisticParam;
import com.nxin.chatbot.sensitiveWord.service.SensitiveWordService;
import com.nxin.chatbot.sensitiveWord.vo.SensitiveWordStatisticVo;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * @author
 * @Description: 敏感词管理
 * @since 1.0.0
 */
@Slf4j
@RestController
@RequestMapping("/api/manage/v1/sensitive-word/")
public class SensitiveWordManageController extends BaseController {
    @Resource
    private SensitiveWordService sensitiveWordService;

    /**
     * 敏感词过滤统计（按日期分组，按一次问答去重）
     * 支持根据时间区间、userId、enterprise_id、digital_human_code、ip_address、content_check_type、hit_source 等条件查询
     * 同 question_id 下问题/回复多行合并为 1 次，结果取最严重 check_result（3-拒绝 &gt; 2-疑似 &gt; 1-通过）；question_id 为空按行计
     *
     * @param param 查询参数
     * @return 统计结果列表
     */
    @PostMapping("statistic/day")
    public SysResult<?> getStatisticByDay(@RequestBody SensitiveWordStatisticParam param) {
        log.info("[敏感词统计]，请求参数：{}", param);
        List<SensitiveWordStatisticVo> result = sensitiveWordService.getStatisticByDay(param);
        return SysResult.success(result);
    }

    /**
     * 敏感词过滤总数统计（按一次问答去重）
     * 统计去重后 check_result 三种状态总数：1-通过，2-疑似，3-拒绝；无筛选条件，返回全量
     *
     * @return 统计结果
     */
    @PostMapping("statistic/total")
    public SysResult<?> getTotalStatistic() {
        return SysResult.success(sensitiveWordService.getTotalStatistic());
    }

    /**
     * 查询去重后的 req_url 列表
     * 用于在统计查询中作为过滤条件，支持多选
     *
     * @return req_url 列表
     */
    @GetMapping("req-url/list")
    public SysResult<?> getDistinctReqUrlList() {
        log.info("[查询去重req_url列表]");
        List<String> reqUrlList = sensitiveWordService.getDistinctReqUrlList();
        return SysResult.success(reqUrlList);
    }

}
