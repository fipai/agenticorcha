package com.nxin.chatbot.schedule.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.conversation.dao.ChatMessageConversationDao;
import com.nxin.chatbot.conversation.dao.ChatMessageHistoryDao;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.schedule.dao.ScheduleTaskInstanceDao;
import com.nxin.chatbot.schedule.domain.ScheduleTaskInstance;
import com.nxin.chatbot.schedule.dto.SchedulePageRequest;
import com.nxin.chatbot.schedule.dto.ScheduleTaskRecordMessagePageRequest;
import com.nxin.chatbot.schedule.dto.ScheduleTaskOperateRequest;
import com.nxin.chatbot.schedule.service.ScheduleTaskService;
import com.nxin.common.entity.SysResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 任务执行记录与结果会话查询接口。
 */
@Tag(name = "定时任务记录")
@RestController
@RequestMapping("/api/manage/v1/schedule/task-record")
public class ScheduleTaskRecordController extends BaseController {

    @Resource
    private ScheduleTaskService scheduleTaskService;
    @Resource
    private ScheduleTaskInstanceDao scheduleTaskInstanceDao;
    @Resource
    private ChatMessageConversationDao chatMessageConversationDao;
    @Resource
    private ChatMessageHistoryDao chatMessageHistoryDao;

    @Operation(summary = "我的已执行任务实例（结果会话视图）")
    @PostMapping("/list/my-executed-instances")
    public SysResult<?> listMyExecutedInstances(HttpServletRequest httpRequest, @RequestBody SchedulePageRequest request) {
        if (request != null) {
            Long currentUserId = getLoginUserBoId(httpRequest);
            if (currentUserId != null) {
                request.setUserId(currentUserId);
            }
        }
        return SysResult.success(scheduleTaskService.listMyTaskConversations(request));
    }

    @Operation(summary = "按实例查询任务结果会话历史（仅执行人）")
    @PostMapping("/instance/messages")
    public SysResult<?> instanceMessages(HttpServletRequest httpRequest, @RequestBody ScheduleTaskOperateRequest request) {
        Long operatorUserId = resolveOperatorUserId(httpRequest, request == null ? null : request.getOperatorUserId());
        if (request == null || request.getTaskInstanceId() == null) {
            return SysResult.fail("taskInstanceId 不能为空");
        }
        if (operatorUserId == null) {
            return SysResult.fail("未获取到当前登录用户");
        }
        ScheduleTaskInstance inst = scheduleTaskInstanceDao.selectByIdAndExecutor(
                request.getTaskInstanceId(), operatorUserId);
        if (inst == null) {
            return SysResult.fail("实例不存在或无权限");
        }
        if (inst.getResultConversationId() == null || inst.getResultConversationId().isBlank()) {
            JSONObject res = new JSONObject();
            res.put("taskInstanceId", inst.getId());
            res.put("resultConversationId", null);
            res.put("list", List.of());
            return SysResult.success(res);
        }
        if (!isTaskConversation(inst.getResultConversationId())) {
            return SysResult.fail("任务结果会话不存在或类型不匹配");
        }
        List<ChatMessageHistory> list = chatMessageHistoryDao.selectAllByConversationId(inst.getResultConversationId());
        JSONObject res = new JSONObject();
        res.put("taskInstanceId", inst.getId());
        res.put("resultConversationId", inst.getResultConversationId());
        res.put("list", list == null ? List.of() : list);
        return SysResult.success(res);
    }

    @Operation(summary = "按实例分页查询任务结果会话历史（仅执行人）")
    @PostMapping("/instance/messages/page")
    public SysResult<?> instanceMessagesPage(HttpServletRequest httpRequest, @RequestBody ScheduleTaskRecordMessagePageRequest request) {
        Long operatorUserId = resolveOperatorUserId(httpRequest, request == null ? null : request.getOperatorUserId());
        if (request == null || request.getTaskInstanceId() == null) {
            return SysResult.fail("taskInstanceId 不能为空");
        }
        if (operatorUserId == null) {
            return SysResult.fail("未获取到当前登录用户");
        }
        ScheduleTaskInstance inst = scheduleTaskInstanceDao.selectByIdAndExecutor(
                request.getTaskInstanceId(), operatorUserId);
        if (inst == null) {
            return SysResult.fail("实例不存在或无权限");
        }
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null || request.getPageSize() < 1 ? 20 : Math.min(request.getPageSize(), 200);
        if (inst.getResultConversationId() == null || inst.getResultConversationId().isBlank()) {
            JSONObject res = new JSONObject();
            res.put("taskInstanceId", inst.getId());
            res.put("resultConversationId", null);
            res.put("total", 0);
            res.put("pageNum", pageNum);
            res.put("pageSize", pageSize);
            res.put("list", List.of());
            return SysResult.success(res);
        }
        if (!isTaskConversation(inst.getResultConversationId())) {
            return SysResult.fail("任务结果会话不存在或类型不匹配");
        }
        ChatMessageConversation q = new ChatMessageConversation();
        q.setConversationId(inst.getResultConversationId());
        q.setPageNum(pageNum);
        q.setPageSize(pageSize);
        int total = chatMessageHistoryDao.getPortalChatSessionMessageListByConversationIdCountTotal(q);
        List<ChatMessageHistory> list = total > 0
                ? chatMessageHistoryDao.getPortalChatSessionMessageListByConversationId(q)
                : List.of();
        JSONObject res = new JSONObject();
        res.put("taskInstanceId", inst.getId());
        res.put("resultConversationId", inst.getResultConversationId());
        res.put("total", total);
        res.put("pageNum", pageNum);
        res.put("pageSize", pageSize);
        res.put("list", list);
        return SysResult.success(res);
    }

    private Long resolveOperatorUserId(HttpServletRequest httpRequest, Long fallbackOperatorUserId) {
        Long currentUserId = getLoginUserBoId(httpRequest);
        if (currentUserId != null) {
            return currentUserId;
        }
        return fallbackOperatorUserId;
    }

    private boolean isTaskConversation(String conversationId) {
        ChatMessageConversation conversation = chatMessageConversationDao.selectByConversationId(conversationId);
        return conversation != null && Integer.valueOf(2).equals(conversation.getConversationType());
    }
}
