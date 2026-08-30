package com.nxin.chatbot.digital.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.digital.domain.arithmetic.ScriptInfo;
import com.nxin.chatbot.digital.service.ScriptInfoService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author 文永远
 */
@RestController
@Slf4j
@RequestMapping("/api/portal/v1/script/")
public class ScriptInfoPortalController extends BaseController {

    @Resource
    private ScriptInfoService scriptInfoService;

    /**
     * 执行脚本
     *
     * @param param
     * @return
     */
    @RequestMapping("execute/callback")
    public void executeCallback(ScriptInfo param) {
        log.info("ScriptInfoController.executeCallback, id:{}", param);
        scriptInfoService.executeScriptCallback(param);
    }


}
