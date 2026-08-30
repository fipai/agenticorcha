package com.nxin.chatbot.action.enums;

/**
 * echarts 图形类型枚举
 */
public enum EchartsTypeEnum {

    TREE("tree", "树形图"),
    LINE("line", "折线图"),
    METRIC_TREAD_LINE("metricTreadLine", "折线图"),
    BAR("bar", "bar图"),
    METRIC_ATTRIBUTION_BAR("metricAttributionBar", "归因分析bar图"),
    LINEAGE_TREE("lineageTree","树形图（血缘）"),
    COST_LINEAGE_TREE("costLineageTree","成本树形图（血缘）"),
    MAP("map","map（猪病分布）"),
    AREA_REGION("areaRegion","区域面积图"),
    RELATION("relation","穿透图（限制三层）"),
    ;

    private String type;

    private String desc;


    EchartsTypeEnum() {
    }

    public String getType() {
        return type;
    }

    public String getDesc() {
        return desc;
    }

    EchartsTypeEnum(String type, String desc) {
        this.type = type;
        this.desc = desc;
    }

    @Override
    public String toString() {
        return "EchartsTypeEnum{" +
                "type='" + type + '\'' +
                ", desc='" + desc + '\'' +
                '}';
    }
}
