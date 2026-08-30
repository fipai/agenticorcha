package com.nxin.chatbot.schedule.domain;

import lombok.Data;

import java.util.Date;

@Data
public class ScheduleTaskExecutor {
    private Long id;
    private Long taskDefId;
    private Long userId;
    /**
     * 执行人姓名快照
     */
    private String userName;
    private Integer sortOrder;
    private Integer status;
    private Date createdTime;
    private Date updatedTime;
}
