package com.nxin.chatbot.common.constants;

/**
 * @Description: echarts 相关常量
 * @Author: wenyongyuan
 * @Date: 2024/1/26
 **/
public class EchartsConstant {

    /**
     * 指标穿透分析高于该值警示色表示
     */
    public static final double LINEAGE_WARNING_RATIO = 0.3;
    /**
     * 指标穿透 node宽度 = 该值 *名称最大长度
     */
    public static final double LINEAGE_NODE_WIDTH_RATIO = 6.5;

    /**
     * 穿透图node 宽度因子
     */
    public static final double RELATION_ECHARTS_NODE_WIDTH_RATIO = 6.5;
    /**
     * 穿透图 最大深度
     */
    public static final int RELATION_ECHARTS_MAX_FLOOR = 3;
}
