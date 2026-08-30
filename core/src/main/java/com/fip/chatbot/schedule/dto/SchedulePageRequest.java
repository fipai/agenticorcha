package com.fip.chatbot.schedule.dto;

import com.fip.common.entity.PageInfo;
import lombok.EqualsAndHashCode;
import lombok.Data;
import lombok.ToString;

@Data
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
public class SchedulePageRequest extends PageInfo {
    private Long userId;
    private Long taskDefId;
}
