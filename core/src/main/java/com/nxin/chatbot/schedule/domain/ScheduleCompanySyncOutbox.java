package com.nxin.chatbot.schedule.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.util.Date;

@Data
public class ScheduleCompanySyncOutbox {
    private Long id;
    private Long taskInstanceId;
    private String opType;
    private String idempotencyKey;
    private Long statusSeq;
    private String payloadJson;
    private Integer status;
    private Integer retryCount;
    private String lastError;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updatedTime;
}
