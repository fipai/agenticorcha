package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.FdrnAlgorithm;
import com.nxin.chatbot.digital.domain.FdrnAlgorithmQuery;
import com.nxin.chatbot.digital.domain.FdrnAlgorithmResult;
import com.nxin.chatbot.digital.service.FdrnAlgorithmService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author 86186
 */
@RestController
@Slf4j
@RequestMapping("/api/fdrn/")
public class FdrnAlgorithmController extends BaseController {

    @Resource
    private FdrnAlgorithmService fdrnAlgorithmService;

    // 查询列表
    @RequestMapping("queryList")
    public SysResult<?> queryList(@RequestBody FdrnAlgorithmQuery query) {
        log.info("FdrnAlgorithmController.queryList, query:{}", query);
        return fdrnAlgorithmService.queryList(query);
    }

    // 查询详情
    @RequestMapping("queryDetail")
    public SysResult<?> queryDetail(Long id) {
        log.info("FdrnAlgorithmController.queryDetail, id:{}", id);
        return fdrnAlgorithmService.queryDetail(id);
    }

    @RequestMapping("queryExecuteResult")
    public SysResult<?> queryExecuteResult(Long id) {
        log.info("FdrnAlgorithmController.queryExecuteResult, id:{}", id);
        return fdrnAlgorithmService.queryExecuteResult(id);
    }

    // 更新脚本
    @RequestMapping("updateScript")
    public SysResult<?> updateScript(@RequestBody FdrnAlgorithm fdrnAlgorithm) {
        log.info("FdrnAlgorithmController.updateScript, fdrnAlgorithm:{}", fdrnAlgorithm);
        return fdrnAlgorithmService.updateScript(fdrnAlgorithm);
    }

    // 执行
    @RequestMapping("execute")
    public SysResult<?> execute(@RequestBody FdrnAlgorithm fdrnAlgorithm) {
        log.info("FdrnAlgorithmController.execute, id:{}", fdrnAlgorithm);
        return fdrnAlgorithmService.execute(fdrnAlgorithm);
    }

    // 写入结果
    @RequestMapping("writeResult")
    public SysResult<?>  writeResult(@RequestBody FdrnAlgorithmResult fdrnAlgorithmResult) {
        log.info("FdrnAlgorithmController.writeResult, fdrnAlgorithmResult:{}", fdrnAlgorithmResult);
        fdrnAlgorithmService.writeResult(fdrnAlgorithmResult);
        return SysResult.success(fdrnAlgorithmResult);
    }
}
