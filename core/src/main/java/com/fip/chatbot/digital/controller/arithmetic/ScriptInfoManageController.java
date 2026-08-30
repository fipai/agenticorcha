package com.fip.chatbot.digital.controller.arithmetic;

import com.fip.chatbot.common.base.BaseController;
import com.fip.chatbot.digital.domain.arithmetic.ScriptInfo;
import com.fip.chatbot.digital.service.ScriptInfoService;
import com.fip.common.entity.SysResult;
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
@RequestMapping("/api/manage/v1/script/")
public class ScriptInfoManageController extends BaseController {

    @Resource
    private ScriptInfoService scriptInfoService;


    /**
     * 查询执行结果
     *
     * @param id
     * @return
     */
    @RequestMapping("queryExecuteResult")
    public SysResult<?> queryExecuteResult(Long id) {
        log.info("ScriptInfoController.queryExecuteResult, id:{}", id);
        return scriptInfoService.queryExecuteResult(id);
    }


    /**
     * 执行脚本
     *
     * @param param
     * @return
     */
    @RequestMapping("execute")
    public SysResult<?> execute(@RequestBody ScriptInfo param) {
        log.info("ScriptInfoController.execute, id:{}", param);
        return scriptInfoService.executeScript(param.getId());
    }


}
