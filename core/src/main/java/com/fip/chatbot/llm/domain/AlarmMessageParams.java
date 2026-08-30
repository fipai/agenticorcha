package com.nxin.chatbot.llm.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: 预警消息
 * @Author: wenyongyuan
 * @Date: 2023/12/26
 **/
@Data
public class AlarmMessageParams implements Serializable {

    @Serial
    private static final long serialVersionUID = -1703587063000L;

    /**
     * 集团id
     */
    private String groupId;

    /**
     * 猪场id
     */
    private String pigFarmId;

    /**
     * 企业id 大数据默认 2404981（信农猪场）
     */
    private String  enterpriseId;


    /**
     * 用户id
     */
    private String userId;

}
