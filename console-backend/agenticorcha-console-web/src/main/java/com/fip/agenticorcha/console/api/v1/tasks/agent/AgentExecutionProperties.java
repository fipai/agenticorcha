package com.fip.agenticorcha.console.api.v1.tasks.agent;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 任务中心的 agent 执行开关与参数。
 *
 * <p>默认关闭：打开这个开关，run 才会被交给同机的 {@code orcha-direct-llm} 真跑一次
 * （真调模型、真花钱）。关着的时候 run 落 {@code FAILED/AGENT_EXECUTION_DISABLED} ——
 * 如实说「开关没开」，而不是假装「执行器不存在」。
 */
@Data
@Component
@ConfigurationProperties(prefix = "agenticorcha.agent")
public class AgentExecutionProperties {

    /** 总开关。关闭时 run 落 FAILED/AGENT_EXECUTION_DISABLED，不伪装成「已执行」。 */
    private boolean enabled = false;

    /** 传给 direct-llm 的模型标识（direct-llm 按 model_id 匹配 llm_configs）。 */
    private String llmName = "default";

    /** 温度。direct-llm 的 agent_data.temperature 必须是字符串。 */
    private String temperature = "0.7";

    /** 角色提示词，作为 system prompt 下发给模型。 */
    private String roleSettings = "你是企业任务中心的执行助手，负责按任务目标给出可核查的结论。";

    /** 任务目标与输入参数的截断长度，防止超长输入打爆上下文。 */
    private int maxInputChars = 8000;

    /** 执行线程数（线程不是进程，不额外占内存）。 */
    private int workerThreads = 2;

    /** 排队上限。满了直接判失败，不阻塞 HTTP 请求线程。 */
    private int queueCapacity = 128;
}
