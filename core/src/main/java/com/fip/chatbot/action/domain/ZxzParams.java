package com.nxin.chatbot.action.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: 猪小智相关
 * @Author: wenyongyuan
 * @Date: 2023/12/26
 **/
@Data
public class ZxzParams implements Serializable {

    @Serial
    private static final long serialVersionUID = -1703587063000L;

    /**
     * 集团id
     */
    private String groupId;

    /**
     * 企业id 大数据默认 2404981（信农猪场）
     */
    private String enterpriseId;

    /**
     * 猪场id
     */
    private String pigFarmId;

    /**
     * 用户id
     */
    private String userId;


    /**
     * 异常关键字
     */
    private String exceptionKeywords;


    /**
     * 人员描述
     */
    private String taskDescription;


    /**
     * 栋舍id
     */
    private String seedFieldId;

    /**
     * 异常名称
     */
    private String warningName;






}
