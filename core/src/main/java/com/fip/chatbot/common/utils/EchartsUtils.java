package com.nxin.chatbot.common.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.enums.EchartsTypeEnum;
import com.nxin.chatbot.action.vo.EchartsParams;
import com.nxin.chatbot.common.elasticsearch.ElasticSearchUtil;
import com.nxin.chatbot.common.utils.echarts.RelationEchartsUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;

import java.util.Map;

import static com.nxin.chatbot.echarts.service.impl.EchartsOptionBuilds.TEMPLATE_ECHARTS;

/**
 * @Classname EchartsUtils
 * @Description echarts 工具类
 * @Date 2024/04/25 09:31:55
 * @Author WenYongYuan
 */
@Slf4j
public class EchartsUtils {


    /**
     * area region series item 模板
     */
    public static final JSONObject AREA_REGION_SERIES_ITEM = ElasticSearchUtil.getInstance().GetRequestFormats("json/AreaRegionSeriesItem.json");
    private static final String[] COLOR_ARR = new String[]{"#6193f9","#1EE882","#5d7092","#f6bd16"};


    public static JSONObject buildOption(EchartsParams echartsParams) {
        String type = echartsParams.getType();
        if (EchartsTypeEnum.LINE.getType().equals(type)) {
            return buildLineOption(echartsParams);
        } else if (EchartsTypeEnum.BAR.getType().equals(type)) {
            return buildBarOption(echartsParams);
        }
        return new JSONObject();
    }

    public static JSONObject buildOption(Map<String, Object> param) {
        Object type = param.get("type");
        if (EchartsTypeEnum.AREA_REGION.getType().equals(type)){
          return buildAreaRegionOption(param);
        }
        return new JSONObject();
    }


    public static JSONObject buildLineOption(EchartsParams echartsParams) {
        JSONObject optionData = handlerData(echartsParams);
        log.info("返回的optionData:{}", optionData);
        if (!ObjectUtils.isEmpty(optionData)) {
            // 3、 获取 template_option 补充数据
            return handlerDefaultOption(optionData, EchartsTypeEnum.LINE.getType());
        }
        return new JSONObject();
    }

    public static JSONObject buildBarOption(EchartsParams echartsParams) {
        JSONObject optionData = handlerData(echartsParams);
        log.info("返回的optionData:{}", optionData);
        if (!ObjectUtils.isEmpty(optionData)) {
            // 3、 获取 template_option 补充数据
            return handlerDefaultOption(optionData, EchartsTypeEnum.BAR.getType());
        }
        return new JSONObject();
    }
    public static JSONObject buildAreaRegionOption(Map<String, Object> param) {
        JSONObject optionData = handlerDataOfAreaRegion(param);
        log.info("返回的optionData:{}", optionData);
        if (!ObjectUtils.isEmpty(optionData)) {
            // 3、 获取 template_option 补充数据
            return handleAreaRegionOption(optionData);
        }
        return new JSONObject();
    }


    /**
     * 返回解析数据
     *
     * @param echartsParams
     * @return
     */
    private static JSONObject handlerData(EchartsParams echartsParams) {
        JSONObject data = echartsParams.getData();
        if (CollectionUtils.isEmpty(data)) {
            throw new RuntimeException("参数为空！");
        }

        JSONObject res = new JSONObject();
        int size = data.size();
        JSONArray xData = new JSONArray(size);
        JSONArray yData = new JSONArray(size);
        for (String key : data.keySet()) {
            xData.add(key);
            yData.add(data.getString(key));
        }
        String valueName = echartsParams.getValueName();
        String valueUnit = echartsParams.getValueUnit();
        String title = echartsParams.getTitle();
        res.put("title", StringUtils.isEmpty(title) ? "" : title);
        res.put("xData", xData);
        res.put("yData", yData);
        res.put("name", StringUtils.isEmpty(valueName) ? "" : valueName);
        res.put("valueUnit", StringUtils.isEmpty(valueUnit) ? "" : valueUnit);
        return res;
    }


    /**
     * 返回解析数据(区域面积)
     *
     * @param map
     * @return
     */
    private static JSONObject handlerDataOfAreaRegion(Map<String, Object> map) {
        Object titleObj = map.get("title");
        Object legendNameArrObj = map.get("legendNameArr");
        Object valueNameObj = map.get("valueName");
        Object valueUnitObj = map.get("valueUnit");
        Object xDataObj = map.get("x");
        Object y0Obj = map.get("y0");
        Object y1Obj = map.get("y1");
        Object y2Obj = map.get("y2");
        Object y3Obj = map.get("y3");
        if (null == y0Obj && null == y1Obj && null== y2Obj && null == y3Obj){
           throw new RuntimeException("y轴数据为空！");
        }
        JSONObject res = new JSONObject();
        String title = "";
        if (titleObj != null) {
            title = titleObj.toString();
        }
        res.put("title", title);
        if (xDataObj != null) {
            res.put("xData", JSONArray.parseArray(xDataObj.toString(), String.class));
        }
        if (y0Obj != null) {
            res.put("y0", JSONArray.parseArray(JSON.toJSONString(y0Obj), String.class));
        }
        if (y1Obj != null) {
            res.put("y1", JSONArray.parseArray(JSON.toJSONString(y1Obj), String.class));
        }
        if (y2Obj != null) {
            res.put("y2", JSONArray.parseArray(JSON.toJSONString(y2Obj), String.class));
        }
        if (y3Obj != null) {
            res.put("y3", JSONArray.parseArray(JSON.toJSONString(y3Obj), String.class));
        }
        if (legendNameArrObj != null) {
            res.put("legendName", JSONArray.parseArray(JSON.toJSONString(legendNameArrObj), String.class));
        }else {
            res.put("legendName", new JSONArray());
        }
        String name = "";
        if (valueNameObj != null) {
            name = valueNameObj.toString();
        }
        res.put("name", name);
        String valueUnit = "";
        if (valueUnitObj != null) {
            valueUnit = valueUnitObj.toString();

        }
        res.put("valueUnit", valueUnit);
        return res;
    }

    private static JSONObject handlerDefaultOption(JSONObject optionData, String templateKey) {
        JSONObject optionOrigin = TEMPLATE_ECHARTS.getJSONObject(templateKey);
        JSONArray legendName = optionData.getJSONArray("legendName");
        JSONObject option = JSONObject.parseObject(optionOrigin.toJSONString());
        option.getJSONObject("title").put("text", optionData.getString("name"));
        option.getJSONObject("xAxis").put("data", optionData.getJSONArray("xData"));
        if (legendName!= null && !legendName.isEmpty()){
            option.getJSONObject("legend").put("data", legendName);
        }
        option.getJSONArray("series").getJSONObject(0).put("data", optionData.getJSONArray("yData"));
        if (StringUtils.isNotBlank(optionData.getString("valueUnit"))){
            option.getJSONObject("yAxis").put("name", optionData.getString("valueUnit"));
        }
        if (StringUtils.isNotBlank(optionData.getString("name"))) {
            option.getJSONArray("series").getJSONObject(0).put("name", optionData.getString("name"));
            option.getJSONObject("legend").getJSONArray("data").add(optionData.getString("name"));
        }
        String seriesLabel = optionData.getString("seriesLabel");
        if (StringUtils.isNotBlank(seriesLabel)) {
            option.getJSONArray("series").getJSONObject(0).put("label", optionData.getJSONObject("seriesLabel"));
        }
        return option;
    }


    private static JSONObject handleAreaRegionOption(JSONObject optionData) {
        JSONObject optionOrigin = TEMPLATE_ECHARTS.getJSONObject("areaRegion");
        // 这样之后不会影响源对象
        JSONObject option = JSONObject.parseObject(optionOrigin.toJSONString());
        option.getJSONObject("title").put("text", optionData.getString("title"));
        option.getJSONObject("legend").put("data", optionData.getJSONArray("legendName"));
        option.getJSONObject("xAxis").put("data", optionData.getJSONArray("xData"));
        return handleSeriesOfAreaRegion(option, optionData);
    }

    private static JSONObject handleSeriesOfAreaRegion(JSONObject option, JSONObject optionData) {
        JSONArray legendName = optionData.getJSONArray("legendName");
        JSONArray series = new JSONArray();
        for (int i = 0; i < 4; i++) {
            String keyName = "y" + i;
            String name = "";
            JSONArray yData = optionData.getJSONArray(keyName);
            if (null == yData || yData.isEmpty()) {
                continue;
            }
            if (legendName != null && !legendName.isEmpty() && legendName.size() > i) {
                Object legendObj = legendName.get(i);
                if (legendObj != null) {
                    name = legendObj.toString();
                }
            }
            JSONObject seriesItem = JSONObject.parseObject(AREA_REGION_SERIES_ITEM.toString());
            seriesItem.put("name", name);
            seriesItem.put("data", yData);
            JSONObject normal = seriesItem.getJSONObject("itemStyle").getJSONObject("normal");
            String color = COLOR_ARR[i];
            normal.put("color", color);
            normal.getJSONObject("lineStyle").put("color", color);
            normal.getJSONObject("areaStyle").getJSONObject("color").getJSONArray("colorStops").getJSONObject(1).put("color", color);
            seriesItem.getJSONObject("itemStyle").put("normal", normal);
            series.add(seriesItem);
        }
        option.put("series", series);
        return option;
    }


}
