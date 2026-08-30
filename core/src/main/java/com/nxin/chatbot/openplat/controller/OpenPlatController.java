package com.nxin.chatbot.openplat.controller;

import com.nxin.chatbot.openplat.service.OpenPlatService;
import com.nxin.common.entity.SysResult;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;

/**
 * 农信开放平台接口
 *
 * @author slj
 * @date 2023/06/06 18:21
 **/
@RestController
@RequestMapping("/api/openplat/v1/")
public class OpenPlatController {

    @Resource
    private OpenPlatService openPlatService;

    @RequestMapping("auth/token")
    public SysResult<?> getAuthToken(){
        String authToken = openPlatService.getAuthToken();
        return SysResult.success("服务返回成功", authToken);

    }
}
