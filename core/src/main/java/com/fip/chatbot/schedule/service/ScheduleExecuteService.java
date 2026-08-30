package com.nxin.chatbot.schedule.service;

import org.springframework.data.redis.connection.stream.MapRecord;

/**
 * 阶段 C：XREADGROUP + CAS + 执行 + 终态 + XACK
 */
public interface ScheduleExecuteService {

    void pollAndExecute();

    void consumeAndExecuteOne(MapRecord<String, String, String> record);

    void consumeAndExecuteOne(long taskInstanceId);
}
