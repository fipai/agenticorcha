package com.nxin.chatbot.digital.domain.param;

import com.nxin.chatbot.digital.domain.function.FunctionRelation;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * @Description: function relation 请求参数
 * 功能关系
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class FunctionRelationParam extends FunctionRelation implements Serializable {

    private List<Long> relationIdList;


    @Serial
    private static final long serialVersionUID = 1697010538000L;

}


