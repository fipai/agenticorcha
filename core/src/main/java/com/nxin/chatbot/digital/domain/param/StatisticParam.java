package com.nxin.chatbot.digital.domain.param;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 统计
 * StatisticParam
 */
@Data
public class StatisticParam implements Serializable {

    /**
     * 数字人code
     */
    private String humanCode;
    /**
     * 系统id
     */
    private Integer systemId;

    /**
     * 用户id
     */
    private Long userId;

    /**
     * 开始日期
     */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private Date startDay;
    /**
     * 结束日期（查询时归一化为当天 23:59:59.999）
     */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private Date endDay;

    /**
     * 模型名称
     */
    private String modelName;

    /**
     * 企业ID（Org）
     */
    private String enterpriseId;

    /**
     * 业务集团ID（WebhookVo.groupId；非会话文件夹）
     */
    private String groupId;

    /**
     * 排行 TopN，默认 10，最大 100
     */
    private Integer rankLimit;

    /**
     * 问题 ID（下钻查询）
     */
    private String questionId;

    @Serial
    private static final long serialVersionUID = 1216200972317647105L;
}