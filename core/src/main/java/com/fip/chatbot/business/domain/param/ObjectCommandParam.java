package com.nxin.chatbot.business.domain.param;

import com.nxin.chatbot.business.domain.ObjectCommand;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;

/**
 * 业务类型对象
 * business_object
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class ObjectCommandParam extends ObjectCommand implements Serializable {
    /**
     * 名称
     */
    private String name;


    private String summary;

    /**
     * 图标
     */
    private String iconUrl;

    @Serial
    private static final long serialVersionUID = 2187815968633719929L;
}