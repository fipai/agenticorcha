package com.nxin.chatbot.digital.vo;

import java.io.Serializable;
import lombok.Data;

@Data
public class ReplyTimingSummaryVo implements Serializable {

    private Long requestCount;
    private Double successRate;
    private Double avgTotalMs;
    private Integer p95TotalMs;
    private Double p99TotalMs;
    private Double avgFirstWaitMs;
    private Integer p95FirstWaitMs;
    private Double avgPreChannelMs;
    private Integer p95PreChannelMs;
    private Double avgFirstWaitTotalMs;
}
