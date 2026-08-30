package com.nxin.chatbot.digital.vo;

import java.io.Serializable;
import lombok.Data;

@Data
public class ReplyTimingGroupVo implements Serializable {

    private String groupKey;
    private String groupLabel;
    private Long requestCount;
    private Double successRate;
    private Double avgTotalMs;
    private Integer p95TotalMs;
    private Double avgFirstWaitMs;
    private Double avgPreChannelMs;
    private Double sharePercent;
}
