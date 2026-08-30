package com.nxin.chatbot.llm.dto;

import com.alibaba.fastjson2.JSONObject;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description:
 * @Author: 猪场用户
 * @Date: 2023/12/27
 **/
@Data
public class PigFarmUserInfo implements Serializable {

    @Serial
    private static final long serialVersionUID = -1703654457;

    /**
     * 猪场id
     */
    private String pigFarmId;

    /**
     * 猪场名称
     */
    private String pigFarmName;

    /**
     * 用户信息列表
     */
    private JSONObject info;
}
