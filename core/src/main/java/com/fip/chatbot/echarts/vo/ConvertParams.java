package com.nxin.chatbot.echarts.vo;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.common.utils.DateUtils;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 服务端echarts组件成图参数
 * 思路：
 * 1、中间嫁接层，提供模板样式共使用
 * 2、支持echarts option 自主上传
 * 3、
 *
 * @author slj
 * @date 2023/12/06 14:55
 **/
@Data
public class ConvertParams implements Serializable {
    @Serial
    private static final long serialVersionUID = -3970592343589437003L;

    /**
     * 生成图片类型：支持 png  jpeg
     */
    private String type = "png";
    /**
     * 默认图片宽度 1000
     */
    private Integer width = 1000;
    /**
     * 默认图片高度 562
     */
    private Integer height = 562;
    /**
     * 默认返回base64字符串
     */
    private Boolean base64 = true;
    /**
     * 默认下载资源 false
     */
    private Boolean download = false;
    /**
     * echarts option
     */
    private JSONObject option;

    /**
     * 前缀
     */
    private String prefix = DateUtils.dateTimeNow(DateUtils.HHMMSSSSS);


    public ConvertParams() {
    }

    public ConvertParams(Integer width, Integer height, JSONObject option) {
        this.width = width;
        this.height = height;
        this.option = option;
    }
}
