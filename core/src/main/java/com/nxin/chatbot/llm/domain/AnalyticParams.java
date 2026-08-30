package com.nxin.chatbot.llm.domain;

import com.alibaba.fastjson2.JSONArray;
import lombok.Data;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * 分析模型接口参数对象
 *
 * @author slj
 * @date 2023/08/25 11:11
 **/
@Data
@ToString
public class AnalyticParams implements Serializable {
    @Serial
    private static final long serialVersionUID = -1967832628170645154L;
    private JSONArray user_chats;
    private Params params;
}
