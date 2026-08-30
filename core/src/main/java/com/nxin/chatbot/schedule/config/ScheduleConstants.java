package com.nxin.chatbot.schedule.config;

import com.nxin.chatbot.common.constants.RedisConstants;

/**
 * 与方案 doc/2026-04-15 4.1 节 key 一致
 */
public final class ScheduleConstants {
    public static final String KEY_DELAYED = RedisConstants.PLAT_PREFIX + "schedule:delayed";
    public static final String KEY_READY_STREAM = RedisConstants.PLAT_PREFIX + "schedule:ready:stream";
    public static final String KEY_READY_LIST = RedisConstants.PLAT_PREFIX + "schedule:ready:list";
    public static final String KEY_DLQ_STREAM = RedisConstants.PLAT_PREFIX + "schedule:dlq:stream";
    public static final String CONSUMER_GROUP = "schedule-worker-group";
    public static final String OP_CREATE = "CREATE";
    public static final String OP_IN_PROGRESS = "IN_PROGRESS";
    public static final String OP_TERMINAL = "TERMINAL";
    public static final String KEY_EXECUTOR_RR_PREFIX = RedisConstants.PLAT_PREFIX + "schedule:executor-rr:";
    public static final String KEY_DATASET_TOKEN_PREFIX = RedisConstants.PLAT_PREFIX + "schedule:dataset-token:";
    public static final String KEY_DATASET_TOKEN_LOCK_PREFIX = RedisConstants.PLAT_PREFIX + "schedule:dataset-token:lock:";

    private ScheduleConstants() {
    }
}
