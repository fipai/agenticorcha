package com.nxin.chatbot.schedule.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 定时任务模块开关与参数，可由 Apollo 覆盖
 */
@Data
@Component
@ConfigurationProperties(prefix = "chatbot.schedule")
public class ScheduleProperties {
    public static final String READY_QUEUE_STREAM = "stream";
    public static final String READY_QUEUE_LIST = "list";
    /**
     * 是否启用调度与消费（默认关闭，需显式打开）
     */
    private boolean enabled = false;
    private int dispatchBatchSize = 50;
    private long workerBlockMs = 200L;
    private int workerReadCount = 5;
    /**
     * ready 队列模式：stream/list。Redis 3.2 不支持 stream，需配置为 list。
     */
    private String readyQueueMode = READY_QUEUE_STREAM;
    /**
     * PEL 巡检间隔
     */
    private long pendingScanIntervalMs = 5000L;
    /**
     * PEL 回收最小空闲时长
     */
    private long minIdleTimeMs = 60000L;
    /**
     * 单次回收数量
     */
    private int claimBatchSize = 100;
    /**
     * 最大投递次数，超过则进入 DLQ
     */
    private int maxDeliveryCount = 10;
    /**
     * RUNNING 超时阈值
     */
    private long runningTimeoutMs = 300000L;
    /**
     * outbox 回放批量
     */
    private int outboxReplayBatchSize = 200;
    /**
     * 公司任务同步 client 开关：默认关闭，仅保留逻辑入口
     */
    private boolean companySyncClientEnabled = false;
    private String defaultTenant = "default";
    /**
     * 默认数字人 code（仅 MANUAL 且无 code 时兜底，宜走配置中心）
     */
    private String defaultDigitalHumanCode = "";

    /**
     * 多执行人错位间隔全局默认与校验上限（Apollo：chatbot.schedule.executor-stagger.*）
     */
    private ExecutorStagger executorStagger = new ExecutorStagger();

    public int getExecutorStaggerDefaultSeconds() {
        return executorStagger.getDefaultSeconds();
    }

    public int getExecutorStaggerMaxSpanSeconds() {
        return executorStagger.getMaxSpanSeconds();
    }

    public int getExecutorStaggerMaxIntervalSeconds() {
        return executorStagger.getMaxIntervalSeconds();
    }

    /**
     * 多执行人错位：defaultSeconds 为同批次总跨度（秒），按人数均分步进间隔。
     */
    @Data
    public static class ExecutorStagger {
        /** 批次总跨度默认值（秒） */
        private int defaultSeconds = 30;
        private int maxSpanSeconds = 600;
        private int maxIntervalSeconds = 120;
    }

    public boolean isListReadyQueueMode() {
        return READY_QUEUE_LIST.equalsIgnoreCase(readyQueueMode);
    }
}
