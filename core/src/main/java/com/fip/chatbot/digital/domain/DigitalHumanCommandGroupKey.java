package com.nxin.chatbot.digital.domain;

import java.io.Serializable;
import lombok.Data;

/**
 * digital_human_command_group
 * @author slj
 */
@Data
public class DigitalHumanCommandGroupKey implements Serializable {
    /**
     * 数字人ID
     */
    private Long id;

    /**
     * 指令分类ID
     */
    private Long groupId;

    private static final long serialVersionUID = 1L;
}