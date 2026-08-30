package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * @author jinxl
 */
@Data
public class FdrnAlgorithm implements Serializable {
    @Serial
    private static final long serialVersionUID = 20250619L;

    private Long id;

    private String title;

    private String tagName;

    private String introduce;

    private String scriptRemark;

    private Integer type;

    private String scriptInfo;

    private Date createTime;
    private Date updateTime;

    private FdrnAlgorithmResult fdrnAlgorithmResult;
}