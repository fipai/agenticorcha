package com.nxin.chatbot.schedule.service.impl;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.schedule.domain.*;
import com.nxin.chatbot.schedule.enums.ExecuteModeEnum;
import com.nxin.chatbot.schedule.enums.ExecutionChannelEnum;
import com.nxin.chatbot.schedule.exception.NonRetryableScheduleException;
import com.nxin.chatbot.schedule.service.ExecutionChannelService;
import com.nxin.chatbot.schedule.service.handler.AgentTaskHandler;
import com.nxin.chatbot.schedule.service.handler.BizApiTaskHandler;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 通道路由仅读实例快照（§2.1 禁止歧义、§12.1.1）：<b>不得</b>以 {@code task_type} 选通道。  
 * {@link #resolveChannel} 决定 {@link ExecutionChannelEnum}；
 * 当前 Agent 链路统一收敛为 {@code AGENT_CHANNEL}，并在 {@link com.nxin.chatbot.schedule.service.handler.AgentTaskHandler}
 * 内部按 {@code skill_id} 细分“技能执行/数字人执行”。  
 * {@code BIZ_API} 走 {@link com.nxin.chatbot.schedule.service.handler.BizApiTaskHandler} 预留实现。
 */
@Slf4j
@Service
public class ExecutionChannelServiceImpl implements ExecutionChannelService {

    @Resource
    private AgentTaskHandler agentTaskHandler;
    @Resource
    private BizApiTaskHandler bizApiTaskHandler;

    @Override
    public ExecutionChannelEnum resolveChannel(ScheduleTaskInstance instance) {
        String mode = StringUtils.isBlank(instance.getExecuteMode()) ? ExecuteModeEnum.AGENT : instance.getExecuteMode();
        if (ExecuteModeEnum.BIZ_API.equalsIgnoreCase(mode)) {
            return ExecutionChannelEnum.BIZ_API_CHANNEL;
        }
        if (!ExecuteModeEnum.AGENT.equalsIgnoreCase(mode)) {
            return ExecutionChannelEnum.UNSUPPORTED;
        }
        return ExecutionChannelEnum.AGENT_CHANNEL;
    }

    @Override
    public TaskExecutionResult execute(ScheduleTaskInstance instance, ScheduleTaskDef def) {
        ExecutionChannelEnum ch = resolveChannel(instance);
        log.info("taskInstanceId={} traceId={} channel={}", instance.getId(), instance.getTraceId(), ch);
        if (ch == ExecutionChannelEnum.UNSUPPORTED) {
            return TaskExecutionResult.builder().success(false).resultCode("UNSUPPORTED").resultMessage("执行模式非 AGENT 或未实现").build();
        }
        if (ch == ExecutionChannelEnum.BIZ_API_CHANNEL) {
            return bizApiTaskHandler.execute(instance, def);
        }
        if (ch == ExecutionChannelEnum.AGENT_CHANNEL) {
            return agentTaskHandler.execute(instance, def);
        }
        throw new NonRetryableScheduleException("未覆盖的通道: " + ch);
    }
}
