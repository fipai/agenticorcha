package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.function.FunctionCategory;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * FunctionCategoryDetailVo
 *
 * @author
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class FunctionCategoryDetailVo extends FunctionCategory implements Serializable {
    /**
     * 分类id
     */
    private int categoryId;
    /**
     * name
     */
    private String name;

    private String code;

    /**
     * 位置
     */
    private String position;

    @Serial
    private static final long serialVersionUID = 1719458850000L;
}