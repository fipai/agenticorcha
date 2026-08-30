package com.nxin.chatbot.digital.vo;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

@Data
public class ReplyTimingDayTrendVo implements Serializable {

    private Date date;
    private Long requestCount;
    private Double avgTotalMs;
    private Integer p95TotalMs;
    private Double avgFirstWaitMs;
    private Double avgPreChannelMs;
}
