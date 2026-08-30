package com.nxin.chatbot.action.enums;

/**
 * 指标类型
 */
public enum MetricTypeEnum {

    METRIC_LINEAGE("metric_lineage", EchartsTypeEnum.LINEAGE_TREE.getType(), "穿透分析","指标血缘（穿透）关系 tree"),
    METRIC_TREAD("metric_trend", EchartsTypeEnum.METRIC_TREAD_LINE.getType(), "走势", "指标最近一年指标 line"),
    METRIC_ATTRIBUTION_ANALYSIS("metric_attribution_analysis", EchartsTypeEnum.METRIC_ATTRIBUTION_BAR.getType(), "归因分析","指标归因分析 bar"),
    LOADING_COST_TREAD("landing_cost_trend", EchartsTypeEnum.METRIC_TREAD_LINE.getType(), "落地成本走势", "仔猪落地成本，时间段传入 line"),
    COST_LINEAGE("cost_lineage", EchartsTypeEnum.COST_LINEAGE_TREE.getType(), "穿透分析","成本血缘（穿透）关系 tree"),
    COST_TREAD("cost_trend", EchartsTypeEnum.METRIC_TREAD_LINE.getType(), "走势", "成本最近一年指标 line")
    ;

    private String typeName;

    private String seriesType;

    /**
     * title 后缀
     */
    private String titleSuffix;



    private String desc;

    MetricTypeEnum() {
    }

    MetricTypeEnum(String typeName, String seriesType, String titleSuffix, String desc) {
        this.typeName = typeName;
        this.seriesType = seriesType;
        this.titleSuffix = titleSuffix;
        this.desc = desc;
    }

    public String getTypeName() {
        return typeName;
    }

    public String getSeriesType() {
        return seriesType;
    }

    public String getTitleSuffix() {
        return titleSuffix;
    }

    public String getDesc() {
        return desc;
    }

    @Override
    public String toString() {
        return "MetricTypeEnum{" +
                "typeName='" + typeName + '\'' +
                ", seriesType='" + seriesType + '\'' +
                ", titleSuffix='" + titleSuffix + '\'' +
                ", desc='" + desc + '\'' +
                '}';
    }
}
