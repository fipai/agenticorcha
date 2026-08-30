package com.nxin.chatbot.conversation.controller;

import com.nxin.chatbot.common.utils.IpUtils;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 聊天会话内网接口（服务端对服务端，不经 CAS 登录）。
 */
@Slf4j
@RestController
@RequestMapping("/api/internal/v1/message/channel/")
public class ChatMessageInternalController {

    @Resource
    private ChatMessageService chatMessageService;

    /**
     * 内网会话消息列表。
     * <p>
     * 请求体：conversationId（必填）、pageNum、pageSize；
     * historyId（可选，向上翻页游标）；
     * endTimestamp（可选，毫秒时间戳，仅返回 create_time 早于等于该时间的消息）。
     */
    @PostMapping("session/message/list")
    public SysResult<?> getInternalChatSessionMessageList(HttpServletRequest request,
                                                          @RequestBody ChatMessageConversation chatMessageConversation) {
        log.info("[内网会话消息列表] ip={}, 请求参数：{}", IpUtils.getIpAddr(request), chatMessageConversation);
        return chatMessageService.getInternalChatSessionMessageList(chatMessageConversation);
    }
}
