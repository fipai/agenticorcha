package com.nxin.chatbot.schedule.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.nxin.chatbot.schedule.support.FlexibleLongListDeserializer;
import lombok.Data;

import java.util.Date;
import java.util.List;

@Data
public class ScheduleTaskCreateRequest {
    private String taskName;
    private String taskDescMd;
    /**
     * 未传时服务端按 AGENT
     */
    private String executeMode;
    private String taskSource;
    private String digitalHumanCode;
    private String taskType;
    /**
     * 业务系统ID（与会话systemId一致）
     */
    private Integer systemId;
    private String cronExpr;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date onceTriggerTime;
    private String payloadJson;
    private Long executorUserId;
    @JsonAlias("executor_user_ids")
    @JsonDeserialize(using = FlexibleLongListDeserializer.class)
    private List<Long> executorUserIds;
    private String executorUserName;
    private List<String> executorUserNames;
    private String executorRouteStrategy;
    private Integer executorStaggerSeconds;
    private String skillId;
    private Integer pushType;
    private String emailTo;
    private String tenantId;
    private Long operatorUserId;
}
