package com.nxin.chatbot.llm.domain;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 通道一：请求参数 Params
 *
 * @author slj
 * @date 2023/08/25 11:08
 **/
@Data
public class Params implements Serializable {
    @Serial
    private static final long serialVersionUID = -3879881886141635599L;
    private String role_name;
    private String model_name;
    private String temperature;
    private JSONObject home_data;
    private JSONObject agent_data;
    private String feedback_id;
    private String callback_api;
    private JSONObject authorization;
    private JSONArray skills;
    private List<String> knowledge;
}