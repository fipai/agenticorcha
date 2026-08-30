package com.nxin.chatbot.echarts.service;

import com.nxin.chatbot.echarts.vo.ConvertParams;
import com.nxin.chatbot.echarts.vo.ConvertResult;

/**
 * echarts 服务端组件成图输出服务
 */
public interface EchartsExportService {

    /**
     * 1、echarts生成图片接口
     * v1 2023-12-18
     * 默认生成 800*450 png图片
     * 核心参数 option 与echarts v5.4.3 一致
     * @param convertParams 参数
     * @return url
     */
    String echartsConvert(ConvertParams convertParams);


    void checkConvertParams(ConvertParams convertParams);
}
