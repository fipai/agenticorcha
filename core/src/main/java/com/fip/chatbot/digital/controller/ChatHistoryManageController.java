package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.utils.ExcelUtils;
import com.nxin.chatbot.digital.domain.StageHistoryParam;
import com.nxin.chatbot.llm.domain.ChatStageDetail;
import com.nxin.chatbot.llm.domain.ChatStageList;
import com.nxin.chatbot.llm.service.ChatStageListService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.List;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2024/3/21
 **/
@RestController
@RequestMapping("/api/manage/v1/history")
@Slf4j
public class ChatHistoryManageController extends BaseController {


    @Resource
    private ChatStageListService chatStageListService;


    /**
     * 查询日志列表
     *
     * @param stageHistoryParam
     * @return
     */
    @GetMapping("/stage/list")
    public SysResult<?> getChatStageList(StageHistoryParam stageHistoryParam) {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】获取chat stage list：【{}】", userId, stageHistoryParam);
        return chatStageListService.queryPageList(stageHistoryParam);
    }


    /**
     * 导出日志分析
     * @param stageHistoryParam
     * @param response
     * @throws IOException
     */
    @RequestMapping("/stage/detail/export")
    public void exportStageDetail(StageHistoryParam stageHistoryParam, HttpServletResponse response) throws IOException {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】导出stage list：【{}】", userId, stageHistoryParam);
        List<ChatStageList> list = chatStageListService.queryDetailList(stageHistoryParam);
        String title = "日志分析详情"; //标题名
        String sheetName = "日志分析详情"; //表名
        //需要导出的数据
        ExcelUtils.exportExcel(list, title, sheetName, ChatStageList.class, title + System.currentTimeMillis(), response);
    }
    /**
     * 查询日志详情
     *
     * @param id
     * @return
     */
    @GetMapping("/stage/{id}/detail")
    public SysResult<?> getChatStageDetail(@PathVariable("id") Long id) {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】获取chat stage detail：【{}】", userId, id);
        return chatStageListService.queryDetail(id);
    }


    /**
     * 查询日志prompt详情
     * @param id
     * @return
     */
    @PostMapping("/stage/promptDetail")
    public SysResult<?> getChatStagePromptDetail(@RequestBody ChatStageDetail detail) {
        Long userId = getLoginUserBoId();
        log.info("用户:【{}】获取chat stage prompt detail：【{}】", userId, detail);
        return chatStageListService.queryPromptDetail(detail);
    }
}



