package com.nxin.chatbot.common.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.enums.EchartsTypeEnum;
import lombok.extern.slf4j.Slf4j;


import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static com.nxin.chatbot.echarts.service.impl.EchartsOptionBuilds.TEMPLATE_ECHARTS;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2024/5/10
 **/
@Slf4j
public class MapEchartsUtils {


    /**
     * ##  map
     *
     * @param optionData
     * @return
     */
    public static JSONObject handleMapOption(JSONObject optionData) {
        JSONObject optionOrigin = TEMPLATE_ECHARTS.getJSONObject(EchartsTypeEnum.MAP.getType());
        // 深度克隆
        JSONObject option = JSONObject.parseObject(optionOrigin.toString());
        JSONArray data = optionData.getJSONArray("data");
        String title = optionData.getString("title");
        option.getJSONObject("title").put("text", title);
        JSONObject seriesFirst = option.getJSONArray("series").getJSONObject(0);
        seriesFirst.put("data", data);
        seriesFirst.put("name", optionData.getString("seriesName"));
        option.getJSONObject("legend").put("data", optionData.getJSONArray("legendNameData"));
        option.getJSONObject("visualMap").put("min", optionData.getInteger("min"));
        option.getJSONObject("visualMap").put("max", optionData.getInteger("max"));
        Integer[] arr = new Integer[]{optionData.getInteger("min"), optionData.getInteger("max")};
        option.getJSONObject("visualMap").getJSONObject("inRange").put("symbolSize", arr);
        JSONArray series = new JSONArray();
        series.add(seriesFirst);
        option.put("series", series);
        return option;
    }


    /**
     * 根据接口返回的数据解析数据
     *
     * @param
     * @return
     */
    public static JSONObject handlerDataOfMap(JSONObject data) {
        JSONObject resultObj = new JSONObject();
        JSONArray mapData = data.getJSONArray("data");
        String title = "";
        if (StringUtils.isNotBlank(data.getString("title"))) {
            title = data.getString("title");
        }
        String seriesName = "";
        if (StringUtils.isNotBlank(data.getString("name"))) {
            seriesName = data.getString("name");
        }
        resultObj.put("seriesName", seriesName);
        resultObj.put("title", title);
        HashSet<String> legendNameData = new HashSet<>();
        double min = 0.0;
        double max = 5.00;
        List<JSONObject> seriesData = new ArrayList<>();
        if (mapData!=null && !mapData.isEmpty()){
            min = JSONObject.parseObject(mapData.getFirst().toString()).getDoubleValue("value");
            for (Object mapDatum : mapData) {
                JSONObject jsonObject = JSONObject.parseObject(mapDatum.toString());
                String name = jsonObject.getString("name");
                if (StringUtils.isBlank(name)) {
                    continue;
                }
                JSONObject dataItem = new JSONObject();
                name = name.replace("省", "");
                name = name.replace("市", "");
                if (("内蒙古自治区").equals(name)){
                    name = "内蒙古";
                }else if (("广西壮族自治区").equals(name)){
                    name = "广西";
                }else if (("西藏自治区").equals(name)){
                    name ="西藏";
                }else if (("宁夏回族自治区").equals(name)){
                    name ="宁夏";
                }else if ("新疆维吾尔自治区".equals(name)){
                    name ="新疆";
                }
                Double value = jsonObject.getDouble("value");
                dataItem.put("name", name);
                dataItem.put("value", value);
                if (value != null) {
                    if (value > max) {
                        max = value;
                    }
                    if (value < min) {
                        min = value;
                    }
                }
                seriesData.add(dataItem);
            }
        }
        legendNameData.add(seriesName);
        resultObj.put("min", min);
        resultObj.put("max", max);
        resultObj.put("legendNameData", legendNameData);
        resultObj.put("data", seriesData);
        log.info("返回的信息是：{}", resultObj.toString());
        return resultObj;
    }


}
