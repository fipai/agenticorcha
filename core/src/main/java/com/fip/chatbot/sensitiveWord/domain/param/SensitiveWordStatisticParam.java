package com.nxin.chatbot.sensitiveWord.domain.param;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import java.util.List;

/**
 * 敏感词统计查询参数
 * 
 * @author system
 * @date 2025-01-XX
 */
@Data
public class SensitiveWordStatisticParam implements Serializable {

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 企业ID
     */
    private Long enterpriseId;

    /**
     * 数字人编码
     */
    private String digitalHumanCode;

    /**
     * IP地址
     */
    private String ipAddress;

    /**
     * 开始日期
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    @DateTimeFormat(pattern = "yyyy-MM-dd['' HH:mm:ss]")
    private Date startDay;

    /**
     * 结束日期
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    @DateTimeFormat(pattern = "yyyy-MM-dd['' HH:mm:ss]")
    private Date endDay;

    /**
     * 请求URL列表（支持多选过滤）
     */
    private List<String> reqUrlList;

    /**
     * 校验对象：1-问题，2-回复，3-图片（预留）；为空则不过滤
     */
    private Integer contentCheckType;

    /**
     * 命中来源：0-未命中，1-本地规则，2-第三方敏感词，3-图片审核（预留）；为空则不过滤
     */
    private Integer hitSource;

    @Serial
    private static final long serialVersionUID = 2373398387433022322L;
}

