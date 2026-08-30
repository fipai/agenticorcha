package com.nxin.chatbot.schedule.controller;

import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.schedule.dto.ScheduleTaskCreateRequest;
import com.nxin.chatbot.schedule.dto.SchedulePageRequest;
import com.nxin.chatbot.schedule.dto.ScheduleTaskOperateRequest;
import com.nxin.chatbot.schedule.dto.ScheduleTaskUpdateRequest;
import com.nxin.chatbot.schedule.exception.NonRetryableScheduleException;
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

/**
 * 任务管理 API：创建、暂停、恢复、删除、立即执行、取消实例、我的任务列表。
 */
@Tag(name = "定时任务")
@RestController
@RequestMapping("/api/manage/v1/schedule/task")
public class ScheduleTaskController extends BaseController {

    @Resource
    private ScheduleTaskService scheduleTaskService;

    @Operation(summary = "创建定时任务（写定义 + 首条实例 + ZADD）")
    @PostMapping("/create")
    public SysResult<?> create(HttpServletRequest httpRequest, @RequestBody ScheduleTaskCreateRequest request) {
        if (request == null) {
            return SysResult.fail("请求体不能为空");
        }
        Long currentUserId = getLoginUserBoId(httpRequest);
        if (currentUserId != null) {
            request.setOperatorUserId(currentUserId);
        }
        if (request.getExecutorUserId() == null
                && (request.getExecutorUserIds() == null || request.getExecutorUserIds().isEmpty())) {
            return SysResult.fail("executorUserId 或 executorUserIds 不能为空");
        }
        long id = scheduleTaskService.createTask(request);
        return SysResult.success(id);
    }

    @Operation(summary = "编辑定时任务（更新定义并重排待执行实例）")
    @PostMapping("/update")
    public SysResult<?> update(HttpServletRequest httpRequest, @RequestBody ScheduleTaskUpdateRequest request) {
        if (request != null) {
            Long currentUserId = getLoginUserBoId(httpRequest);
            if (currentUserId != null) {
                request.setOperatorUserId(currentUserId);
            }
        }
        return SysResult.success(scheduleTaskService.updateTask(request));
    }

    @Operation(summary = "暂停任务")
    @PostMapping("/pause")
    public SysResult<?> pause(HttpServletRequest httpRequest, @RequestBody ScheduleTaskOperateRequest request) {
        return SysResult.success(scheduleTaskService.pauseTask(request.getTaskDefId(), resolveOperatorUserId(httpRequest, request)));
    }

    @Operation(summary = "恢复任务")
    @PostMapping("/resume")
    public SysResult<?> resume(HttpServletRequest httpRequest, @RequestBody ScheduleTaskOperateRequest request) {
        return SysResult.success(scheduleTaskService.resumeTask(request.getTaskDefId(), resolveOperatorUserId(httpRequest, request)));
    }

    @Operation(summary = "删除任务（软删除）")
    @PostMapping("/delete")
    public SysResult<?> delete(HttpServletRequest httpRequest, @RequestBody ScheduleTaskOperateRequest request) {
        return SysResult.success(scheduleTaskService.deleteTask(request.getTaskDefId(), resolveOperatorUserId(httpRequest, request)));
    }

    @Operation(summary = "立即执行")
    @PostMapping("/trigger-now")
    public SysResult<?> triggerNow(HttpServletRequest httpRequest, @RequestBody ScheduleTaskOperateRequest request) {
        try {
            return SysResult.success(scheduleTaskService.triggerNow(request, resolveOperatorUserId(httpRequest, request)));
        } catch (NonRetryableScheduleException ex) {
            return SysResult.fail(ex.getMessage());
        }
    }

    @Operation(summary = "取消任务实例执行（仅执行人）")
    @PostMapping("/instance/cancel")
    public SysResult<?> cancelInstance(HttpServletRequest httpRequest, @RequestBody ScheduleTaskOperateRequest request) {
        return SysResult.success(scheduleTaskService.cancelInstance(request.getTaskInstanceId(), resolveOperatorUserId(httpRequest, request)));
    }

    @Operation(summary = "我创建的任务列表")
    @PostMapping("/list/created")
    public SysResult<?> listCreated(HttpServletRequest httpRequest, @RequestBody SchedulePageRequest request) {
        fillCurrentUser(httpRequest, request);
        return SysResult.success(scheduleTaskService.listCreatedTasks(request));
    }

    @Operation(summary = "我的任务列表")
    @PostMapping("/list/my-tasks")
    public SysResult<?> listMyTasks(HttpServletRequest httpRequest, @RequestBody SchedulePageRequest request) {
        fillCurrentUser(httpRequest, request);
        return SysResult.success(scheduleTaskService.listMyTasks(request));
    }

    @Operation(summary = "我的任务实例列表")
    @PostMapping("/list/my-instances")
    public SysResult<?> listMyInstances(HttpServletRequest httpRequest, @RequestBody SchedulePageRequest request) {
        fillCurrentUser(httpRequest, request);
        return SysResult.success(scheduleTaskService.listMyTaskInstances(request));
    }

    @Operation(summary = "我的任务会话列表")
    @PostMapping("/list/my-conversations")
    public SysResult<?> listMyConversations(HttpServletRequest httpRequest, @RequestBody SchedulePageRequest request) {
        fillCurrentUser(httpRequest, request);
        return SysResult.success(scheduleTaskService.listMyTaskConversations(request));
    }

    @Operation(summary = "按任务查询实例列表（校验用户）")
    @PostMapping("/list/task-instances")
    public SysResult<?> listTaskInstances(HttpServletRequest httpRequest, @RequestBody SchedulePageRequest request) {
        fillCurrentUser(httpRequest, request);
        return SysResult.success(scheduleTaskService.listInstancesByTask(request));
    }

    private void fillCurrentUser(HttpServletRequest httpRequest, SchedulePageRequest request) {
        if (request == null) {
            return;
        }
        Long currentUserId = getLoginUserBoId(httpRequest);
        if (currentUserId != null) {
            request.getParams().put("userId", currentUserId);
            request.setUserId(currentUserId);
        }
    }

    private Long resolveOperatorUserId(HttpServletRequest httpRequest, ScheduleTaskOperateRequest request) {
        Long currentUserId = getLoginUserBoId(httpRequest);
        if (currentUserId != null) {
            return currentUserId;
        }
        return request == null ? null : request.getOperatorUserId();
    }
}
