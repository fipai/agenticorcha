package com.nxin.chatbot.schedule.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 定时任务模块 Spring 入口：打开 {@code @Scheduled} 与 {@link ScheduleProperties} 配置绑定。
 *
 * <p>模块总体链路（与方案 2.1 对齐）：</p>
 * <ul>
 *   <li>阶段 A（注册）：{@code ScheduleTaskServiceImpl} 写定义/实例（INIT）后入 {@code delayed}。</li>
 *   <li>阶段 B（到期入队）：{@code ScheduleDispatchServiceImpl} 通过 Lua 原子迁移 {@code delayed -> ready:stream}，并批量 INIT→READY。</li>
 *   <li>阶段 C（执行）：{@code ScheduleExecuteServiceImpl} 基于 XREADGROUP + DB CAS 抢占执行，终态后 XACK。</li>
 *   <li>阶段 D（周期续约）：Cron 成功后新建实例并再次入 {@code delayed}。</li>
 *   <li>阶段 E（公司同步）：{@code CompanyTaskSyncServiceImpl} 落 Outbox，{@code OutboxReplayJob} 补偿重放。</li>
 * </ul>
 *
 * <p>当前未完备能力（保留在代码与方案中持续收敛）：PEL 回收/DLQ、重试实例完整退避、邮件投递与公司同步 HTTP 实装。</p>
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(ScheduleProperties.class)
public class ScheduleConfig {
}
