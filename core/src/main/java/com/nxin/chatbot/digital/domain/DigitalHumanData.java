package com.nxin.chatbot.digital.domain;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * digital_human_data
 * @author slj
 */
@Data
public class DigitalHumanData implements Serializable {
    /**
     * ID
     */
    private Long id;

    /**
     * 聊天数量
     */
    private Long chatNum;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    private static final long serialVersionUID = 1L;

    public DigitalHumanData() {
    }

    public DigitalHumanData(Long id, Long chatNum) {
        this.id = id;
        this.chatNum = chatNum;
    }
}