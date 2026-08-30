package com.nxin.chatbot.sse.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Sse web 服务
 *
 * @author slj
 * @date 2022/09/07 17:18
 **/
@Slf4j
@CrossOrigin
@RestController
@RequestMapping("/api/sse/v1/channels")
public class SseWebController extends BaseController {
    @Resource
    private SseEmitterServer sseEmitterServer;
    /**
     * 1 sse 连接服务 chat channel  --测试
     *
     * @param webhookVo 会话参数
     */
    @GetMapping(value = "/sseEvent/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamChatChannel(HttpServletRequest request, HttpServletResponse response, @RequestBody WebhookVo webhookVo) {
        applySseHeaders(response);
        return sseEmitterServer.connect(webhookVo);
    }

    /**
     * 2 sse 连接服务 bypass --测试
     *
     * @param webhookVo 会话参数
     */
    @GetMapping(value = "/bypass/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamBypass(HttpServletRequest request, HttpServletResponse response, @RequestBody WebhookVo webhookVo) {
        applySseHeaders(response);
        // 兼容保留 bypass 路径，实际统一到 SseEmitterServer
        return sseEmitterServer.connect(webhookVo);
    }

    private void applySseHeaders(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("Connection", "keep-alive");
        response.setHeader("X-Accel-Buffering", "no");
    }


}
