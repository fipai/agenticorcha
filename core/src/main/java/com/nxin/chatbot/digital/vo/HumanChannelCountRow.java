package com.nxin.chatbot.digital.vo;

import java.io.Serial;
import java.io.Serializable;
import lombok.Data;

/**
 * 数字人绑定通道数量（列表批量统计）
 */
@Data
public class HumanChannelCountRow implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long humanId;

    private Integer channelCount;
}
