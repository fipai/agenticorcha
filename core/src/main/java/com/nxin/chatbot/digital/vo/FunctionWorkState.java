package com.nxin.chatbot.digital.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 功能工作状态
 */
@Data
@EqualsAndHashCode(callSuper = false)
public class FunctionWorkState {

    private Long id;
    /**
     * code
     */
    private String functionCode;

    /**
     * 名称
     */
    private String functionName;
    /**
     * 工作状态
     */
    private Integer workState = 1;


}
