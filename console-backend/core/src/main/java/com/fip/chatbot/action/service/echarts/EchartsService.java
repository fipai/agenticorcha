package com.fip.chatbot.action.service.echarts;

import com.fip.chatbot.action.vo.EchartsParams;
import com.fip.common.entity.SysResult;

import java.util.Map;

public interface EchartsService {

    /**
     * 生成echarts 图表（目前支持bar line）
     * @param echartsParams
     * @return
     */
    SysResult<?> generateCharts(EchartsParams echartsParams);


    /**
     * 生成区域面积图
     * @param param
     * @return
     */
    SysResult generateAreaRegion(Map<String,Object> param);


    /**
     * 生成关系图
     * @param param
     * @return
     */
    SysResult generateRelationCharts(EchartsParams param);
}
