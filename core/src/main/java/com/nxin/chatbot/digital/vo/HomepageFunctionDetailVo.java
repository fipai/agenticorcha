package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.function.HomepageFunction;
import com.nxin.chatbot.digital.domain.param.FunctionPropertyParam;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * digital_function
 *
 * @author
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class HomepageFunctionDetailVo extends HomepageFunction implements Serializable {

    /**
     * 关联功能id
     */
    private Long functionId;

    /**
     * 子功能列表
     */
    private List<FunctionDetailVo> functionList;

    /**
     * 功能属性参数
     */
    private FunctionPropertyParam functionPropertyParam;

    @Serial
    private static final long serialVersionUID = 1719458850000L;
}