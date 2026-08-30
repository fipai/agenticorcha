package com.nxin.chatbot.schedule.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.util.Date;

@Data
public class ScheduleTaskInstance {
    private Long id;
    private Long taskDefId;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date planTriggerTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date actualTriggerTime;
    private Integer status;
    private Integer retryCount;
    private String workerId;
    private Long executorUserId;
    private Integer staggerIndex;
    private String skillId;
    private Integer pushType;
    private String emailTo;
    private String payloadJson;
    private String executeMode;
    private String taskSource;
    private String digitalHumanCode;
    /**
     * 业务系统ID快照（来自任务定义）
     */
    private Integer systemId;
    private String resultCode;
    private String resultMsg;
    private Long costMs;
    private String traceId;
    private String companyWorkTaskId;
    private Integer companySyncStatus;
    private String companySyncMsg;
    private Long companyStatusSeq;
    private String resultConversationId;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updatedTime;
}
