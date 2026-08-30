package com.nxin.chatbot.enterprise.controller;

import com.nxin.common.entity.SysResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 企业端模块占位：仅保留 datamodel（S6）；其余模块已由独立 Controller 落地。
 */
@RestController
@RequestMapping("/api/ent/v1")
public class EnterpriseModuleStubController {

    private static final String WIP = "企业端数据模型能力建设中（S6 DSL），后续迭代开放";

    @PostMapping("/datamodel/list")
    public SysResult<?> listStub() {
        return SysResult.fail(WIP);
    }

    @GetMapping("/datamodel/ping")
    public SysResult<?> ping() {
        return SysResult.success("ok");
    }
}
