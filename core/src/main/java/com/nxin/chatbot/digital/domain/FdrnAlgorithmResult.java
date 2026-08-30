package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * @author 86186
 */
@Data
public class FdrnAlgorithmResult implements Serializable {
    @Serial
    private static final long serialVersionUID = 20250619L;

    private Long fdrnAlgorithmId;

    private String fdrnAlgorithmVersions;

    private String result;

    private Date createTime;
    private Date updateTime;


}