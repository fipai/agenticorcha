package com.nxin.chatbot.dophin.domain;

import lombok.Data;

import java.util.Date;

/**
 * @Description: 工作流调度信息实体类
 * @Author: wenyongyuan
 * @Date: 2025/7/23
 **/
@Data
public class ProcessSchedule {
    /**
     * 主键ID
     */
    private Integer id;

    /**
     * 流程定义编码
     */
    private Long processDefinitionCode;

    /**
     * 流程定义名称
     */
    private String processDefinitionName;

    /**
     * 项目名称
     */
    private String projectName;

    /**
     * 流程定义描述
     */
    private String definitionDescription;

    /**
     * 开始时间
     */
    private Date startTime;

    /**
     * 结束时间
     */
    private Date endTime;

    /**
     * 时区ID
     */
    private String timezoneId;

    /**
     * CRON表达式
     */
    private String crontab;

    /**
     * 失败策略
     * CONTINUE: 继续
     * END: 结束
     */
    private String failureStrategy;

    /**
     * 警告类型
     * NONE: 无
     * SUCCESS: 成功时警告
     * FAILURE: 失败时警告
     * ALL: 所有情况都警告
     */
    private String warningType;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 用户ID
     */
    private Integer userId;

    /**
     * 用户名
     */
    private String userName;

    /**
     * 发布状态
     * ONLINE: 在线
     * OFFLINE: 离线
     */
    private String releaseState;

    /**
     * 警告组ID
     */
    private Integer warningGroupId;

    /**
     * 流程实例优先级
     * HIGH: 高
     * MEDIUM: 中
     * LOW: 低
     */
    private String processInstancePriority;

    /**
     * 工作分组
     */
    private String workerGroup;

    /**
     * 租户编码
     */
    private String tenantCode;

    /**
     * 环境编码
     */
    private Long environmentCode;

    /**
     * 环境名称
     */
    private String environmentName;
}
