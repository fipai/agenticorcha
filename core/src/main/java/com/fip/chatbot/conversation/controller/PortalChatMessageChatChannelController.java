package com.nxin.chatbot.conversation.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * @author slj 2025-05-14
 * @since 1.0.0
 * @Description: chatchannel通道 聊天会话及聊天消息管理
 */
@Slf4j
@RestController
@RequestMapping("/api/portal/v1/message/channel/")
public class PortalChatMessageChatChannelController extends BaseController {
    @Resource
    private ChatMessageService chatMessageService;

    /**
     * 3、前台：搜索结果列表
     * @return 结果
     */
    @GetMapping("search/result/{questionId}/list")
    public SysResult<?> getPortalChatHistorySearchResultByQuestionId(@PathVariable String questionId) {
        return chatMessageService.getPortalChatHistorySearchResult(questionId);
    }
    /**
     * 5、前台：用户端上报会话已读
     * @param chatMessageConversation 会话信息
     * @return 结果
     */
    @PostMapping("session/read/report")
    public SysResult<?> reportConversationRead(@RequestBody ChatMessageConversation chatMessageConversation) {
        try {
            log.info("[上报会话已读]，用户={}，会话ID={}",chatMessageConversation.getUserId(), chatMessageConversation.getConversationId());
            return chatMessageService.reportConversationRead(chatMessageConversation);
        } catch (RuntimeException e) {
            log.error("上报会话已读异常：{}", e.getMessage(), e);
            return SysResult.fail("上报会话已读异常");
        }
    }

}
