package com.nxin.chatbot.conversation.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.utils.IpUtils;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.domain.ChatMessageConversationGroup;
import com.nxin.chatbot.conversation.service.ChatMessageService;
import com.nxin.common.constants.Constants;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;

/**
 * 聊天会话及消息管理
 * 同时承载 CAS（/api/manage/v1/）、商城（/api/ex/v1/）、Portal（/api/portal/v1/）三条链路，
 * 用户统一通过 getLoginUser(request) 获取。
 *
 * @author slj 2024-12-18
 * @since 1.0.0
 */
@Slf4j
@RestController
@RequestMapping({"/api/manage/v1/message/channel/", "/api/ex/v1/message/channel/"})
public class ChatMessageChatChannelController extends BaseController {

    @Resource
    private ChatMessageService chatMessageService;

    /**
     * 会话列表（conversation_type=1 正常会话 + 3 爱思 claw 推送）。
     * <p>
     * 可选：excludeConversationIdList（需排除的 conversationId 列表）。
     */
    @PostMapping("session/list")
    public SysResult<?> getPortalChatSessionList(HttpServletRequest request, @RequestBody ChatMessageConversation chatMessageConversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        chatMessageConversation.setUserId(Long.parseLong(userVo.getBoId()));
        log.info("[会话列表] 用户={}, 请求参数：{}", userVo, chatMessageConversation);
        return chatMessageService.getPortalChatSessionList(chatMessageConversation);
    }

    /**
     * 历史任务会话列表（仅 conversation_type=2）
     */
    @PostMapping("session/task/history/list")
    public SysResult<?> getTaskHistorySessionList(HttpServletRequest request, @RequestBody ChatMessageConversation chatMessageConversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        chatMessageConversation.setUserId(Long.parseLong(userVo.getBoId()));
        return chatMessageService.getTaskHistorySessionList(chatMessageConversation);
    }

    /**
     * 会话详情
     */
    @PostMapping("session/detail")
    public SysResult<?> getPortalChatSessionDetail(HttpServletRequest request, @RequestBody ChatMessageConversation chatMessageConversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        chatMessageConversation.setUserId(Long.parseLong(userVo.getBoId()));
        return chatMessageService.getPortalChatSessionDetail(chatMessageConversation);
    }

    /**
     * 会话编辑
     */
    @PostMapping("session/update")
    public SysResult<?> updatePortalChatSession(HttpServletRequest request, @RequestBody ChatMessageConversation chatMessageConversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        chatMessageConversation.getParams().put("userId", userVo.getBoId());
        chatMessageConversation.getParams().put("userName", userVo.getShowName());
        try {
            return chatMessageService.updatePortalChatSession(chatMessageConversation);
        } catch (RuntimeException e) {
            log.error("修改会话名称异常：{}", e.getMessage());
            return SysResult.fail("修改会话名称异常");
        }
    }

    /**
     * 会话删除
     */
    @PostMapping("session/delete")
    public SysResult<?> deletePortalChatSession(HttpServletRequest request, @RequestBody ChatMessageConversation chatMessageConversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        chatMessageConversation.getParams().put("userId", userVo.getBoId());
        chatMessageConversation.getParams().put("userName", userVo.getShowName());
        try {
            return chatMessageService.deletePortalChatSession(chatMessageConversation);
        } catch (RuntimeException e) {
            log.error("删除会话异常：{}", e.getMessage());
            return SysResult.fail("删除会话异常");
        }
    }

    /**
     * 批量删除个人会话
     */
    @PostMapping("session/batchDelete")
    public SysResult<?> batchDeletePortalChatSession(HttpServletRequest request, @RequestBody ChatMessageConversation chatMessageConversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        if (chatMessageConversation.getParams() == null) {
            chatMessageConversation.setParams(new HashMap<>());
        }
        chatMessageConversation.getParams().put("userId", userVo.getBoId());
        chatMessageConversation.getParams().put("userName", userVo.getShowName());
        try {
            return chatMessageService.batchDeletePortalChatSession(chatMessageConversation);
        } catch (RuntimeException e) {
            log.error("批量删除会话异常：{}", e.getMessage());
            return SysResult.fail("批量删除会话异常");
        }
    }

    /**
     * 会话消息列表。
     * <p>
     * 请求体：conversationId（必填）、pageNum、pageSize；
     * historyId（可选，chat_message_history.id 游标，向上翻页时传当前最旧消息 id，仅返回更早消息）。
     */
    @PostMapping("session/message/list")
    public SysResult<?> getPortalChatSessionMessageList(HttpServletRequest request, @RequestBody ChatMessageConversation chatMessageConversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        chatMessageConversation.setUserId(Long.parseLong(userVo.getBoId()));
        return chatMessageService.getPortalChatSessionMessageList(chatMessageConversation);
    }

    /**
     * 会话消息列表。
     * <p>
     * 请求体：conversationId（必填）、pageNum、pageSize；
     * historyId（可选，chat_message_history.id 游标，向上翻页时传当前最旧消息 id，仅返回更早消息）。
     */
    @PostMapping("session/message/detail")
    public SysResult<?> getPortalChatSessionMessageDetail(HttpServletRequest request, @RequestBody ChatMessageConversation chatMessageConversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        chatMessageConversation.setUserId(Long.parseLong(userVo.getBoId()));
        return chatMessageService.getPortalChatSessionMessageDetail(chatMessageConversation);
    }

    /**
     * 会话创建
     */
    @PostMapping("session/create")
    public SysResult<?> createPortalChatSession(HttpServletRequest request, @RequestBody ChatMessageConversation chatMessageConversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            log.warn("createPortalChatSession() 用户未登录");
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        chatMessageConversation.getParams().put("userId", userVo.getBoId());
        chatMessageConversation.getParams().put("userName", userVo.getShowName());
        chatMessageConversation.setIpAddress(IpUtils.getIpAddr(request));
        chatMessageConversation.setReqUrl(request.getRequestURL().toString());
        try {
            return chatMessageService.createPortalChatSession(chatMessageConversation);
        } catch (RuntimeException e) {
            log.error("创建会话异常：{}", e.getMessage());
            return SysResult.fail("创建会话异常");
        }
    }

    /**
     * 搜索结果列表
     */
    @GetMapping("search/result/{questionId}/list")
    public SysResult<?> getPortalChatHistorySearchResultByQuestionId(@PathVariable String questionId) {
        return chatMessageService.getPortalChatHistorySearchResult(questionId);
    }

    /**
     * 用户端上报会话已读
     */
    @PostMapping("session/read/report")
    public SysResult<?> reportConversationRead(HttpServletRequest request, @RequestBody ChatMessageConversation chatMessageConversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            log.warn("reportConversationRead() 用户未登录");
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        chatMessageConversation.setUserId(Long.parseLong(userVo.getBoId()));
        try {
            log.info("[上报会话已读] 用户={}, 会话ID={}", userVo, chatMessageConversation.getConversationId());
            return chatMessageService.reportConversationRead(chatMessageConversation);
        } catch (RuntimeException e) {
            log.error("上报会话已读异常：{}", e.getMessage(), e);
            return SysResult.fail("上报会话已读异常");
        }
    }

    @PostMapping("group/create")
    public SysResult<?> createConversationGroup(HttpServletRequest request, @RequestBody ChatMessageConversationGroup group) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        group.setUserId(Long.parseLong(userVo.getBoId()));
        return chatMessageService.createConversationGroup(group);
    }

    @PostMapping("group/update")
    public SysResult<?> updateConversationGroup(HttpServletRequest request, @RequestBody ChatMessageConversationGroup group) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        group.setUserId(Long.parseLong(userVo.getBoId()));
        return chatMessageService.updateConversationGroup(group);
    }

    @PostMapping("group/delete")
    public SysResult<?> deleteConversationGroup(HttpServletRequest request, @RequestBody ChatMessageConversationGroup group) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        group.setUserId(Long.parseLong(userVo.getBoId()));
        return chatMessageService.deleteConversationGroup(group);
    }

    @PostMapping("group/pin")
    public SysResult<?> pinConversationGroup(HttpServletRequest request, @RequestBody ChatMessageConversationGroup group) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        group.setUserId(Long.parseLong(userVo.getBoId()));
        return chatMessageService.pinConversationGroup(group);
    }

    @PostMapping("group/unpin")
    public SysResult<?> unpinConversationGroup(HttpServletRequest request, @RequestBody ChatMessageConversationGroup group) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        group.setUserId(Long.parseLong(userVo.getBoId()));
        return chatMessageService.unpinConversationGroup(group);
    }

    @PostMapping("group/list")
    public SysResult<?> getConversationGroupList(HttpServletRequest request, @RequestBody ChatMessageConversationGroup group) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        group.setUserId(Long.parseLong(userVo.getBoId()));
        return chatMessageService.getConversationGroupList(group);
    }

    @PostMapping("group/session/list")
    public SysResult<?> getGroupSessionList(HttpServletRequest request, @RequestBody ChatMessageConversation conversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        conversation.setUserId(Long.parseLong(userVo.getBoId()));
        return chatMessageService.getGroupSessionList(conversation);
    }

    @PostMapping("session/ungrouped/list")
    public SysResult<?> getUngroupedSessionList(HttpServletRequest request, @RequestBody ChatMessageConversation conversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        conversation.setUserId(Long.parseLong(userVo.getBoId()));
        return chatMessageService.getUngroupedSessionList(conversation);
    }

    @PostMapping("session/moveToGroup")
    public SysResult<?> moveSessionToGroup(HttpServletRequest request, @RequestBody ChatMessageConversation conversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        if (conversation.getParams() == null) {
            conversation.setParams(new HashMap<>());
        }
        conversation.getParams().put("userId", userVo.getBoId());
        return chatMessageService.moveSessionToGroup(conversation);
    }

    @PostMapping("session/batchMoveToGroup")
    public SysResult<?> batchMoveSessionToGroup(HttpServletRequest request, @RequestBody ChatMessageConversation conversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        if (conversation.getParams() == null) {
            conversation.setParams(new HashMap<>());
        }
        conversation.getParams().put("userId", userVo.getBoId());
        return chatMessageService.batchMoveSessionToGroup(conversation);
    }

    @PostMapping("session/batchRemoveFromGroup")
    public SysResult<?> batchRemoveSessionFromGroup(HttpServletRequest request, @RequestBody ChatMessageConversation conversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        if (conversation.getParams() == null) {
            conversation.setParams(new HashMap<>());
        }
        conversation.getParams().put("userId", userVo.getBoId());
        return chatMessageService.batchRemoveSessionFromGroup(conversation);
    }

    @PostMapping("session/pin")
    public SysResult<?> pinSession(HttpServletRequest request, @RequestBody ChatMessageConversation conversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        if (conversation.getParams() == null) {
            conversation.setParams(new HashMap<>());
        }
        conversation.getParams().put("userId", userVo.getBoId());
        return chatMessageService.pinSession(conversation);
    }

    @PostMapping("session/unpin")
    public SysResult<?> unpinSession(HttpServletRequest request, @RequestBody ChatMessageConversation conversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        if (conversation.getParams() == null) {
            conversation.setParams(new HashMap<>());
        }
        conversation.getParams().put("userId", userVo.getBoId());
        return chatMessageService.unpinSession(conversation);
    }

    @PostMapping("session/history/append")
    public SysResult<?> appendSessionHistory(HttpServletRequest request, @RequestBody ChatMessageConversation conversation) {
        UserVo userVo = getLoginUser(request);
        if (userVo == null) {
            return SysResult.fail(Constants.UN_LOGIN_CODE, Constants.UN_LOGIN);
        }
        if (conversation.getParams() == null) {
            conversation.setParams(new HashMap<>());
        }
        conversation.setUserId(Long.parseLong(userVo.getBoId()));
        conversation.getParams().put("userName", userVo.getShowName());
        return chatMessageService.appendSessionHistory(conversation);
    }
}
