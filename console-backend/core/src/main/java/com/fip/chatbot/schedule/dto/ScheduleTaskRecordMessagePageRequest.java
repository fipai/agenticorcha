package com.fip.chatbot.schedule.dto;

import com.fip.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
public class ScheduleTaskRecordMessagePageRequest extends PageInfo {
    private Long taskInstanceId;
    private Long operatorUserId;
}
