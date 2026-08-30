package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.function.DigitalFunction;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * digital_function
 *
 * @author
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class DigitalFunctionVo extends DigitalFunction implements Serializable {
    private String functionName;

    private String functionCode;

    private Long functionId;

    private String functionDescription;

    /**
     * 分类名称
     */
    private String functionCategoryName;

    /**
     * 已选择
     */
    private boolean selected;

    @Serial
    private static final long serialVersionUID = 1719458850000L;
}