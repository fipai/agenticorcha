package com.nxin.chatbot.action.domain;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * @Description: 指标
 * @Author: wenyongyuan
 * @Date: 2023/12/26
 **/
@Data
public class MetricParams implements Serializable {

    @Serial
    private static final long serialVersionUID = -1703587063000L;

    /**
     * 集团id
     */
    private String groupId;

    /**
     * 企业id 大数据默认 2404981（信农猪场）
     */
    private String enterpriseId;

    /**
     * 猪场id
     */
    private String pigFarmId;

    /**
     * 指标名称
     */
    private String metricName;

    /**
     * 指标id
     */
    private String indexId;

    /**
     * 开始日期
     */
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private Date startDate;

    /**
     * 结束日期
     */
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private Date endDate;

    /**
     * 图片高度
     */
    private Integer height;

    /**
     * 图片宽度
     */
    private Integer width;

    /**
     * 疾病名称
     */
    private String illnessName;


}
