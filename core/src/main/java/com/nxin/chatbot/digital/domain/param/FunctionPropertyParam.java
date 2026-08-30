package com.nxin.chatbot.digital.domain.param;

import com.nxin.chatbot.digital.domain.function.FunctionProperty;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 功能属性参数
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class FunctionPropertyParam extends FunctionProperty implements Serializable {

    /**
     * 绑定的数字人（0）表示所有
     */
    private List<Long> associateHumaIdList;


     /**
      * 常用问题列表
      */
    private List<String> frequentQuestionList;


    @Serial
    private static final long serialVersionUID = 1697010538000L;

}


