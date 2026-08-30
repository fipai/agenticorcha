package com.nxin.chatbot.schedule.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.util.Date;
import java.util.List;

@Data
public class ScheduleTaskDef {
    private Long id;
    private String taskCode;
    private String taskName;
    private String taskDescMd;
    private String executeMode;
    private String taskSource;
    private String digitalHumanCode;
    private String taskType;
    /**
     * 业务系统ID（对应chat会话system_id）
     */
    private Integer systemId;
    private String cronExpr;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date onceTriggerTime;
    private String payloadJson;
    private Long executorUserId;
    /**
     * 主执行人姓名快照（与 executor_user_id 对应）
     */
    private String executorUserName;
    /**
     * 多执行人 ID 列表（查询回显，非表字段）
     */
    private List<Long> executorUserIds;
    /**
     * 多执行人姓名列表，顺序与 executorUserIds 一致（查询回显，非表字段）
     */
    private List<String> executorUserNames;
    private String skillId;
    private Integer pushType;
    private String emailTo;
    private String routeStrategy;
    /**
     * 执行人路由：ALL / ROUND_ROBIN / RANDOM
     */
    private String executorRouteStrategy;
    /**
     * 错位间隔秒数；0 表示同刻触发
     */
    private Integer executorStaggerSeconds;
    private Integer retryMax;
    private String retryBackoff;
    private Integer status;
    private Integer isDeleted;
    private Long deletedBy;
    private Date deletedTime;
    private String tenantId;
    private Long createdBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdTime;
    private Long updatedBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updatedTime;
}
