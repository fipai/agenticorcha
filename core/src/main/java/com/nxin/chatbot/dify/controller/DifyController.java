package com.nxin.chatbot.dify.controller;

import com.nxin.chatbot.dify.service.DifyService;
import com.nxin.chatbot.dify.vo.MessageDify;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

/**
 * chat service Dify Client 对话入口
 *
 * @author slj
 * @date 2024/05/09 11:10
 **/
@RestController
@RequestMapping("/dify/")
public class DifyController {

    @Resource
    private DifyService difyService;

    /**
     * 测试-
     * @param httpServletRequest httpServletRequest
     * @param messageDify        messageDify
     * @return SysResult
     * @throws InterruptedException InterruptedException
     */
    @PostMapping("chat/message")
    public SysResult<?> chatMessage(HttpServletRequest httpServletRequest, @RequestBody MessageDify messageDify) throws InterruptedException {
        return difyService.chatMessage(messageDify);
    }
}
