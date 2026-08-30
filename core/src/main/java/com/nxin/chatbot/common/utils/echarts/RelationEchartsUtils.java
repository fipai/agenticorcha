package com.nxin.chatbot.common.utils.echarts;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.enums.EchartsTypeEnum;
import com.nxin.chatbot.action.vo.EchartsParams;
import com.nxin.chatbot.common.constants.EchartsConstant;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.echarts.vo.ConvertParams;
import com.nxin.chatbot.echarts.vo.TreeInfoDto;
import com.nxin.common.utils.CommonUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.CollectionUtils;


import static com.nxin.chatbot.echarts.service.impl.EchartsOptionBuilds.TEMPLATE_ECHARTS;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2024/5/10
 **/
@Slf4j
public class RelationEchartsUtils {

    /**
     * 竖向
     */
    public static final int VERTICAL_DIRECTION = 1;


    /**
     * ##  lineage tree (血缘)
     *
     * @param optionData
     * @return
     */
    public static JSONObject handleRelationOption(JSONObject optionData) {
        JSONObject optionOrigin = TEMPLATE_ECHARTS.getJSONObject(EchartsTypeEnum.RELATION.getType());
        JSONObject option = JSONObject.parseObject(optionOrigin.toString());
        JSONObject data = optionData.getJSONObject("data");
        Integer maxLength = optionData.getInteger("maxLength");
        String title = optionData.getString("title");
        option.getJSONObject("title").put("text", title);
        JSONArray jsonArray = new JSONArray();
        jsonArray.add(data);
        JSONObject seriesFirst = option.getJSONArray("series").getJSONObject(0);
        seriesFirst.put("data", jsonArray);
        JSONObject label = seriesFirst.getJSONObject("label");
        Integer rotate = optionData.getInteger("rotate");
        if (rotate != null) {
            label.put("rotate", rotate);
        }
        String labelPosition = optionData.getString("labelPosition");
        if (StringUtils.isNotBlank(labelPosition)) {
            label.put("position", labelPosition);
        }
        Integer labelDistance = optionData.getInteger("labelDistance");
        if (labelDistance != null) {
            label.put("distance", labelDistance);
        }
        double widthNumber = maxLength * EchartsConstant.RELATION_ECHARTS_NODE_WIDTH_RATIO;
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
     * 根据接口返回的数据解析数据
     *
     * @param param
     * @return
     */
    public static JSONObject handlerDataOfRelation(EchartsParams param) {
        String title = param.getTitle();
        if (StringUtils.isBlank(title)) {
            title = "";
        }
        JSONObject paramObj = param.getData();
        JSONObject resultObj = new JSONObject();
        JSONObject data = new JSONObject();
        String itemName = paramObj.getString("name");
        data.put("name", StringUtils.isBlank(itemName) ? "" : itemName);
        data.put("collapsed", false);
        String itemValue = paramObj.getString("value");
        if (StringUtils.isBlank(itemValue)) {
            itemValue = "";
        }
        String value = String.format("{name|%s}\n{rowStely0|%s}\n", itemName, itemValue);
        data.put("value", value);
        JSONArray children = getChildren(paramObj.getJSONArray("children"), 2);
        data.put("children", children);
        resultObj.put("data", data);
        resultObj.put("title", title);
        JSONArray lengthArr = new JSONArray();
        lengthArr.add(param.getData());
        TreeInfoDto treeInfoDto = new TreeInfoDto();
        treeInfoDto.setNodeSize(0);
        treeInfoDto.setMaxLength(0);
        maxLength(treeInfoDto, lengthArr, 1);
        resultObj.put("maxLength", treeInfoDto.getMaxLength());
        resultObj.put("nodeSize", treeInfoDto.getNodeSize());
        log.info("返回的信息是：{}", resultObj.toString());
        return resultObj;
    }


    /**
     * 组装children
     *
     * @param param
     * @return
     */
    private static JSONArray getChildren(JSONArray param, int floor) {
        if (CollectionUtils.isEmpty(param)) {
            return new JSONArray();
        }
        if (floor > EchartsConstant.RELATION_ECHARTS_MAX_FLOOR) {
            return new JSONArray();
        }
        JSONArray jsonArray = new JSONArray();
        for (Object o : param) {
            JSONObject item = new JSONObject();
            JSONObject jsonObject = JSONObject.parseObject(JSONObject.toJSONString(o));
            JSONArray children = jsonObject.getJSONArray("children");
            item.put("collapsed", false);
            String itemName = jsonObject.getString("name");
            if (StringUtils.isBlank(itemName)) {
                continue;
            }
            String itemValue = jsonObject.getString("value");
            if (StringUtils.isBlank(itemValue)) {
                itemValue = "";
            }
            String value = String.format("{name|%s}\n{rowStely0|%s}\n", itemName, itemValue);
            item.put("value", value);
            item.put("name", itemName);
            if (!CollectionUtils.isEmpty(children)) {
                item.put("children", getChildren(children, floor + 1));
            } else {
                item.put("children", new JSONArray());
            }
            jsonArray.add(item);
        }
        return jsonArray;
    }


    private static TreeInfoDto maxLength(TreeInfoDto treeInfoDto, JSONArray param, int floor) {
        if (null == param || param.isEmpty()) {
            return treeInfoDto;
        }
        if (floor > EchartsConstant.RELATION_ECHARTS_MAX_FLOOR) {
            return treeInfoDto;
        }
        for (Object datum : param) {
            JSONObject data = JSONObject.parseObject(JSONObject.toJSONString(datum));
            String name = data.getString("name");
            int nameLength = CommonUtils.getLengthInUtf8Bytes(name);
            log.info("nameLen:{}", nameLength);
            if (nameLength > treeInfoDto.getMaxLength()) {
                treeInfoDto.setMaxLength(nameLength);
            }
            String value = data.getString("value");
            int valueLength = CommonUtils.getLengthInUtf8Bytes(value);
            log.info("valueLen:{}", valueLength);
            if (valueLength > treeInfoDto.getMaxLength()) {
                treeInfoDto.setMaxLength(valueLength);
            }
            treeInfoDto.setNodeSize(treeInfoDto.getNodeSize() + 1);
            maxLength(treeInfoDto, data.getJSONArray("children"), floor + 1);
        }
        return treeInfoDto;
    }

    /**
     * 计算画布长度和宽度
     *
     * @param jsonObject
     * @return
     */
    public static ConvertParams calculateWidthAndHeight(JSONObject jsonObject, Integer type) {
        double ratio = 1.77;
        ConvertParams convertParams = new ConvertParams();
        Integer nodeSize = jsonObject.getInteger("nodeSize");
        Integer maxLength = jsonObject.getInteger("maxLength");
        log.info("计算画布长度和宽度， maxLength:【{}】, nodeSize:【{}】", maxLength, nodeSize);
        int leave = EchartsConstant.RELATION_ECHARTS_MAX_FLOOR;
        int width = 0;
        int height = 0;
        double total = maxLength * nodeSize * EchartsConstant.LINEAGE_NODE_WIDTH_RATIO;
        // 竖版
        if (type != null && type == VERTICAL_DIRECTION) {
            // 初始的left+right
            int initWidth = 140 + 160;
            total = maxLength * EchartsConstant.LINEAGE_NODE_WIDTH_RATIO * (leave - 1) * 1.8;
            width = (int) (total * 2);
            if (width < 100) {
                width = 100;
            }
            height = (int) (nodeSize * 24 * 3.5);
            if (height < 170) {
                height = 170;
            }
            convertParams.setWidth(width + initWidth);
            convertParams.setHeight(height);
        } else {
            if (total > 3000) {
                width = (int) (total * 0.9);
            } else if (leave > 3 || total > 1500) {
                width = 1700;
            } else if (leave == 2 && total < 600) {
                width = 600;
            } else if (leave == 3 && total < 1000) {
                width = 780;
            }
            convertParams.setWidth(width);
            convertParams.setHeight((int) (width / ratio));
        }
        return convertParams;
    }


}
