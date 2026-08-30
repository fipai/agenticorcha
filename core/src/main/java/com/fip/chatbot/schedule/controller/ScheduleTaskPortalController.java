package com.nxin.chatbot.schedule.controller;

import com.nxin.chatbot.schedule.dto.ScheduleTaskCreateRequest;
import com.nxin.chatbot.schedule.enums.TaskSourceEnum;
import com.nxin.chatbot.schedule.service.ScheduleTaskService;
import com.nxin.common.entity.SysResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 门户定时任务开放接口：与 {@link ScheduleTaskController} 管理端能力对齐子集。
 * <p>
 * 本前缀下的接口<strong>不依赖 CAS / 管理端登录态</strong>；调用方须在 JSON 中显式传执行人
 * （新版推荐 {@code executorUserIds} + {@code executorUserNames}；旧版可仅传 {@code executorUserId}）。
 * 服务端将 {@code operatorUserId}（创建人）固定为首名执行人。
 * 网关或其他前置于本服务的认证若需放行该路径，请在对应环境白名单配置。
 * </p>
 */
@Tag(name = "定时任务（门户）")
@RestController
@RequestMapping("/api/portal/v1/schedule/task")
public class ScheduleTaskPortalController {

    @Resource
    private ScheduleTaskService scheduleTaskService;

    @Operation(summary = "创建定时任务（写定义 + 首条实例 + ZADD；executorUserIds 或 executorUserId 必传，创建人=首执行人）")
    @PostMapping("/create")
    public SysResult<?> create(@RequestBody ScheduleTaskCreateRequest request) {
        if (request == null) {
            return SysResult.fail("请求体不能为空");
        }
        if (request.getExecutorUserId() == null
                && (request.getExecutorUserIds() == null || request.getExecutorUserIds().isEmpty())) {
            return SysResult.fail("executorUserId 或 executorUserIds 不能为空");
        }
        if (request.getExecutorUserId() == null) {
            request.setExecutorUserId(request.getExecutorUserIds().get(0));
        }
        request.setOperatorUserId(request.getExecutorUserId());
        //默认模型创建
        request.setTaskSource(TaskSourceEnum.MANUAL_CREATED);
        long id = scheduleTaskService.createTask(request);
        return SysResult.success(id);
    }
}
