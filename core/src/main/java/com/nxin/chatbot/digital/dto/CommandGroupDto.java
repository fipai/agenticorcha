package com.nxin.chatbot.digital.dto;

import lombok.Data;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: 指令--分类dto
 * @Author: wenyongyuan
 * @Date: 2023/09/20 20:07:52
 **/
@Data
@ToString(callSuper = true)
public class CommandGroupDto implements Serializable {
    @Serial
    private static final long serialVersionUID = 1691983048000L;

    /**
     *分类id
     */
    private Long groupId;

    /**
     * 指令数量
     */
    private Integer commandAmount;
}
