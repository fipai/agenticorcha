package com.nxin.chatbot.dophin.domain;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2025/7/23
 **/

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.Date;

@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class TaskDetail extends ProcessDefinition{

    private Integer scheduleId;

    private Date scheduleCreateTime;

    private Date scheduleUpdateTime;

    private Date scheduleStartTime;

    private Date scheduleEndTime;

    /**
     * 执行类型 1:立即执行 2：定时执行
     */
    private Integer scheduleExecuteType;

    /**
     * cron表达式
     */
    private String scheduleCrontab;


    /**
     * 任务类型 1：海豚
     */
    private Integer taskType;

    /**
     * 状态 OFFLINE
     */
    private String  scheduleReleaseState;



 }
