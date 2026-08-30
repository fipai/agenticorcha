package com.nxin.chatbot.echarts.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.enums.EchartsTypeEnum;
import com.nxin.chatbot.common.elasticsearch.ElasticSearchUtil;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.common.utils.CommonUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * echarts 组件 option 构建实现类
 *
 * @author slj
 * @date 2023/12/19 13:59
 **/
@Slf4j
public class EchartsOptionBuilds {

    /**
     * echarts 模板集
     */
    public static final JSONObject TEMPLATE_ECHARTS = ElasticSearchUtil.getInstance().GetRequestFormats("json/template-echarts.json");


    /**
     * ## 0、option 生成
     * @param paramMap 参数
     * @param array 数据
     * @return echarts option
     */
    public static JSONObject buildOption(Map<String, Object> paramMap, JSONArray array) {
        String templateKey = "line";
        // 1、 获取 template_option 补充数据
        if (paramMap.containsKey("template_option")) {
            templateKey= paramMap.get("template_option").toString();
        }
        // 2、 根据 guid 解析数据
        JSONObject optionData = handlerDada(array, paramMap.get("guid").toString(), templateKey);
        if (!ObjectUtils.isEmpty(optionData)) {
            // 3、 获取 template_option 补充数据
            return handlerOption(optionData, templateKey);
        }
        return  new JSONObject();
    }

    public static JSONObject handlerOption(JSONObject optionData, String templateKey) {
        JSONObject option;
        if ("line".equals(templateKey) || "metricTreadLine".equals(templateKey)){
            option = handlerLineOption(optionData, templateKey);
        } else if ("lineageTree".equals(templateKey)){
            option = handlerLineageTreeOption(optionData);
        } else if ("tree".equals(templateKey)){
            option = handlerTreeOption(optionData);
        } else if ("metricAttributionBar".equals(templateKey)){
            option =  handlerContributionBarOption(optionData);
        } else if ("costLineageTree".equals(templateKey)){
            option = handlerCostLineageTreeOption(optionData);
        }else {
            option = handlerDefaultOption(optionData, templateKey);
        }
        return option;
    }


    /**
     * ## 1、根据GUID解析数据
     * @param array 数据
     * @param guid guid
     * @param templateKey templateKey
     * @return echarts 组件需要数据
     */
    private static JSONObject handlerDada(JSONArray array, String guid, String templateKey) {
        JSONObject res = new JSONObject();
        if (CollectionUtils.isEmpty(array)) {
            return res;
        }
        //1、猪价地区预测接口
        if ("f534d893-8743-11ee-b8cb-9c37f40edd04".equals(guid) || "9aa04d35-fc1f-11f0-88f5-9c37f40edd04".equals(guid)) {
            String title = array.getJSONObject(0).getString("city_name") + "价格预测";
            JSONArray data = array.getJSONObject(0).getJSONArray("predict_pig_price_info");
            JSONArray xData = new JSONArray(data.size());
            JSONArray yData = new JSONArray(data.size());
            for (int i = 0; i < data.size(); i++) {
                JSONObject item = data.getJSONObject(i);
                Set<String> keySet = item.keySet();
                String first = keySet.stream().findFirst().orElse("");
                if (StringUtils.isNotEmpty(first)) {
                    xData.add(first);
                    yData.add(item.getString(first));
                }
            }
            res.put("title", title);
            res.put("name", "价格");
            res.put("xData", xData);
            res.put("yData", yData);
            // 2、猪价地区历史接口
        } else if ("46c58010-e697-11ee-b8cb-9c37f40edd04".equals(guid)){
            String title = array.getJSONObject(0).getString("city_name") + "历史价格";
            JSONArray data = array.getJSONObject(0).getJSONArray("history_pig_price_info");
            JSONArray xData = new JSONArray(data.size());
            JSONArray yData = new JSONArray(data.size());
            for (int i = 0; i < data.size(); i++) {
                JSONObject item = data.getJSONObject(i);
                Set<String> keySet = item.keySet();
                String first = keySet.stream().findFirst().orElse("");
                if (StringUtils.isNotEmpty(first)) {
                    xData.add(first);
                    yData.add(item.getString(first));
                }
            }
            res.put("title", title);
            res.put("name", "价格");
            res.put("xData", xData);
            res.put("yData", yData);
        }
        return res;
    }




    /**
     * ## 2、
     * @param optionData
     * @param templateKey
     * @return
     */
    private static JSONObject handlerLineOption(JSONObject optionData, String templateKey) {
        JSONObject option = handlerDefaultOption(optionData, templateKey);
        List<Double> yData = optionData.getList("yData", Double.class).stream().sorted().toList();
        // 处理y轴幅度
        int decimalPlaces = CommonUtils.getDecimalPlaces(yData.get(0));
        Double deviation = Math.abs(yData.get(0)*0.06);
        double maxMinGap = yData.get(yData.size() - 1) - yData.get(0);
        double ratio = deviation / (maxMinGap);
        if (ratio < 0.05){
            deviation = maxMinGap *0.05;
        }
        Double min = yData.get(0) - deviation;
        min = min >= 0 ? Math.floor(min) : 0;
        Double max = yData.get(yData.size()-1) + deviation;
        String formatLength = "%."+decimalPlaces + "f";
        option.getJSONObject("yAxis").put("min", Double.parseDouble(String.format(formatLength, min)));
        option.getJSONObject("yAxis").put("max", Double.parseDouble(String.format(formatLength, max)));
        return option;
    }

    private static JSONObject handlerDefaultOption(JSONObject optionData, String templateKey) {
        JSONObject optionOrigin = TEMPLATE_ECHARTS.getJSONObject(templateKey);
        JSONObject option = JSONObject.parseObject(optionOrigin.toJSONString());
        option.getJSONObject("title").put("text", optionData.getString("title"));
        option.getJSONObject("xAxis").put("data", optionData.getJSONArray("xData"));
        option.getJSONArray("series").getJSONObject(0).put("data", optionData.getJSONArray("yData"));
        option.getJSONArray("series").getJSONObject(0).put("name", optionData.getString("name"));
        option.getJSONObject("legend").getJSONArray("data").add(optionData.getString("name"));
        String seriesLabel = optionData.getString("seriesLabel");
        if (StringUtils.isNotBlank(seriesLabel)) {
            option.getJSONArray("series").getJSONObject(0).put("label", optionData.getJSONObject("seriesLabel"));
        }
        return option;
    }

    /**
     * ##  tree
     * @param optionData
     * @return
     */
    public static JSONObject handlerTreeOption(JSONObject optionData) {
        JSONObject optionOrigin = TEMPLATE_ECHARTS.getJSONObject(EchartsTypeEnum.TREE.getType());
        JSONObject option = JSONObject.parseObject(optionOrigin.toJSONString());
        option.getJSONObject("title").put("text", optionData.getString("name"));
        JSONArray jsonArray = new JSONArray();
        jsonArray.add(optionData);
        option.getJSONArray("series").getJSONObject(0).put("data", jsonArray);
        return option;
    }

    /**
     * ##  lineage tree (血缘)
     * @param optionData
     * @return
     */
    public static JSONObject handlerLineageTreeOption(JSONObject optionData) {
        JSONObject optionOrigin = TEMPLATE_ECHARTS.getJSONObject(EchartsTypeEnum.LINEAGE_TREE.getType());
        JSONObject option = JSONObject.parseObject(optionOrigin.toString());
        JSONObject data = optionData.getJSONObject("data");
        Integer widthNumber = optionData.getInteger("widthNumber");
        String title = optionData.getString("title");
        option.getJSONObject("title").put("text", title);
        JSONArray jsonArray = new JSONArray();
        jsonArray.add(data);
        JSONObject seriesFirst = option.getJSONArray("series").getJSONObject(0);
        String top = optionData.getString("top");
        if (StringUtils.isNotBlank(top)){
            seriesFirst.put("top", top);
        }
        String bottom = optionData.getString("bottom");
        if (StringUtils.isNotBlank(bottom)){
            seriesFirst.put("bottom", bottom);
        }
        seriesFirst.put("data", jsonArray);
        JSONObject label = seriesFirst.getJSONObject("label");
        Integer rotate = optionData.getInteger("rotate");
        if (rotate != null){
            label.put("rotate", rotate);
        }
        String labelPosition = optionData.getString("labelPosition");
        if (StringUtils.isNotBlank(labelPosition)){
            label.put("position", labelPosition);
        }
        Integer labelDistance = optionData.getInteger("labelDistance");
        if (labelDistance!=null){
            label.put("distance", labelDistance);
        }
        JSONObject rich = label.getJSONObject("rich");
        rich.getJSONObject("name").put("width", widthNumber);
        rich.getJSONObject("rowStely0").put("width", widthNumber);
        rich.getJSONObject("rowStely1").put("width", widthNumber);
        label.put("rich", rich);
        seriesFirst.put("label", label);
        JSONArray series0 = new JSONArray();
        series0.add(seriesFirst);
        option.put("series", series0);
        return option;
    }

    /**
     * ##  lineage tree (成本血缘)
     * @param optionData
     * @return
     */
    public static JSONObject handlerCostLineageTreeOption(JSONObject optionData) {
        JSONObject optionOrigin = TEMPLATE_ECHARTS.getJSONObject(EchartsTypeEnum.COST_LINEAGE_TREE.getType());
        JSONObject option = JSONObject.parseObject(optionOrigin.toString());
        JSONObject data = optionData.getJSONObject("data");
        Integer widthNumber = optionData.getInteger("widthNumber");
        String title = optionData.getString("title");
        option.getJSONObject("title").put("text", title);
        JSONArray jsonArray = new JSONArray();
        jsonArray.add(data);
        JSONObject seriesFirst = option.getJSONArray("series").getJSONObject(0);
        String top = optionData.getString("top");
        if (StringUtils.isNotBlank(top)){
            seriesFirst.put("top", top);
        }
        String bottom = optionData.getString("bottom");
        if (StringUtils.isNotBlank(bottom)){
            seriesFirst.put("bottom", bottom);
        }
        seriesFirst.put("data", jsonArray);
        JSONObject label = seriesFirst.getJSONObject("label");
        Integer rotate = optionData.getInteger("rotate");
        if (rotate != null){
            label.put("rotate", rotate);
        }
        String labelPosition = optionData.getString("labelPosition");
        if (StringUtils.isNotBlank(labelPosition)){
            label.put("position", labelPosition);
        }
        Integer labelDistance = optionData.getInteger("labelDistance");
        if (labelDistance!=null){
            label.put("distance", labelDistance);
        }
        JSONObject rich = label.getJSONObject("rich");
        rich.getJSONObject("name").put("width", widthNumber);
        rich.getJSONObject("rowStely0").put("width", widthNumber);
        rich.getJSONObject("rowStely1").put("width", widthNumber);
        label.put("rich", rich);
        seriesFirst.put("label", label);
        JSONArray series0 = new JSONArray();
        series0.add(seriesFirst);
        option.put("series", series0);
        return option;
    }

    /**
     * ## attribution-analysis  bar (归因分析)
     * @param optionData
     * @return
     */
    public static JSONObject handlerContributionBarOption(JSONObject optionData) {
        JSONObject optionOrigin = TEMPLATE_ECHARTS.getJSONObject(EchartsTypeEnum.METRIC_ATTRIBUTION_BAR.getType());
        JSONObject option = JSONObject.parseObject(optionOrigin.toJSONString());
        option.getJSONArray("title").getJSONObject(0).put("text", optionData.getString("title"));
        Double max = optionData.getDouble("max");
        JSONArray xAxisOption = option.getJSONArray("xAxis");
        JSONObject xAxis0 = xAxisOption.getJSONObject(0);
        JSONObject xAxis1 = xAxisOption.getJSONObject(1);
        max = max * 1.25;
        xAxis0.put("max", max);
        xAxis1.put("max", max);
        JSONArray xAxisArr = new JSONArray();
        xAxisArr.add(xAxis0);
        xAxisArr.add(xAxis1);
        option.put("xAxis", xAxisArr);

        JSONArray yAxisOption = option.getJSONArray("yAxis");
        JSONObject yAxis0 = yAxisOption.getJSONObject(0);
        JSONObject yAxis1 = yAxisOption.getJSONObject(1);
        yAxis0.put("data", optionData.getJSONArray("yAxis0"));
        yAxis1.put("data", optionData.getJSONArray("yAxis1"));
        JSONArray yAxisArr = new JSONArray();
        yAxisArr.add(yAxis0);
        yAxisArr.add(yAxis1);
        option.put("yAxis", yAxisArr);

        JSONArray seriesOption = option.getJSONArray("series");
        JSONObject series0 = seriesOption.getJSONObject(0);
        JSONObject series1 = seriesOption.getJSONObject(1);
        series0.put("data",optionData.getJSONArray("series0"));
        series1.put("data",optionData.getJSONArray("series1"));
        JSONArray seriesArr = new JSONArray();
        seriesArr.add(series0);
        seriesArr.add(series1);
        option.put("series", seriesArr);

        return option;
    }

}
