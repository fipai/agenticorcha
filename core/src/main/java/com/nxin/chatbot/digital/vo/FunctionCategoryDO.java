package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: 功能分类总述
 * @Author: wenyongyuan
 * @Date: 2024/7/25
 **/

@Data
public class FunctionCategoryDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1721871467000L;


    private Long functionId;
    /**
     * 分类集合
     */
    private String functionCategoryStr;
    /**
     * 分类名称集合
     */
    private String functionCategoryNameStr;
}
