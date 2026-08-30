package com.nxin.chatbot.digital.vo;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/** 分位数计算用样本行（按 groupKey 或 statDate 分组）。 */
@Data
public class ReplyTimingMetricSampleVo implements Serializable {

    private String groupKey;
    private Date statDate;
    private Integer totalMs;
}
