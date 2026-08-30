package com.nxin.chatbot.action.vo;

import com.alibaba.fastjson2.JSONObject;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: echarts 参数
 * @Author: wenyongyuan
 * @Date: 2024/4/24
 **/
@Data
public class EchartsParams implements Serializable {
    @Serial
    private static final long serialVersionUID = 1713958102000L;
    /**
     * 数据
     */
    private JSONObject data;

    /**
     * 标题
     */
    private String title;

    /**
     *数据名称（比如：价格）
     */
    private String valueName;

    /**
     * 数据单位（比如：元/公斤）
     */
    private String valueUnit;

    /**
     * 类型
     */
    private String type;
}
