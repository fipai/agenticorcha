package com.nxin.chatbot.digital.controller.arithmetic;

import com.nxin.chatbot.digital.service.ScriptInfoService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 *
 *
 * @author 文永远
 */
@RestController
@Slf4j
@RequestMapping("/api/dolphin/v1/script/")
public class ScriptInfoDolphinController {

    @Resource
    private ScriptInfoService scriptInfoService;


    /**
     * 提供给海豚的接口
     *
     * @param id
     * @return
     */
    @RequestMapping("execute")
    public SysResult<?> execute(@RequestParam("id") Long id) {
        log.info("海豚调度执行了.execute, id:{}", id);
        return scriptInfoService.executeScript(id);
    }


}
