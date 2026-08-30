package com.nxin.chatbot.znt.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.properties.ZntServiceProperties;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 智农通公账号及聊天
 *
 * @author slj
 * @date 2023/08/24 11:22
 **/
@RestController
@RequestMapping("/api/manage/v1/znt/")
@Slf4j
public class ZntChatController extends BaseController {

    @Resource
    private ZntServiceProperties zntServiceProperties;


    /**
     * 1、管理：公众号列表查询接口 -不分页 简单返回
     *
     * @param request    request
     * @param name       公众号名
     * @return 模型通道列表
     */
    @GetMapping("account/sample/list")
    public SysResult<?> getBotChannelSampleList(HttpServletRequest request, String name) {
        Long boId = getLoginUserBoId(request);
        log.info("用户{}查询公众号列表：name={}",boId,name);
        return SysResult.success(zntServiceProperties.findAccountSampleListByName(name));
    }

}
