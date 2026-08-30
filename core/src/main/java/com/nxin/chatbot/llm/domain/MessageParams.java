package com.nxin.chatbot.llm.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: 消息
 * @Author: wenyongyuan
 * @Date: 2024/4/24
 **/
@Data
public class MessageParams implements Serializable {

    @Serial
    private static final long serialVersionUID = -1703587063000L;


    /**
     * 当前人userId
     */
    private String userId;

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
     * 用户姓名
     */
    private String name;

    /**
     * 消息内容
     */
    private String content;

    /**
     * 移动手机号
     */
    private String mobilePhone;
}
