package com.fip.chatbot.schedule.domain;

import lombok.Builder;
import lombok.Value;

/** 新任务中心调用旧 Agent 链路时使用的稳定、结构化入口参数。 */
@Value
@Builder
public class StructuredAgentExecutionRequest {
    String taskRunId;
    String tenantId;
    String taskName;
    String goal;
    String agentCode;
    String skillId;
    String inputJson;
    Long executorUserId;

    /**
     * 非空表示「本轮不执行」。
     *
     * <p>不能用「返回 null」表达跳过 —— {@code AgentTaskHandler.execute} 拿到 null 会
     * 退回旧 webhook 通道照样把 agent 跑起来，而任务中心这边没有对应的 run，
     * 产物无处可落。显式的跳过信号才能真正「不执行」。
     */
    String skipReason;
}
