package com.nxin.chatbot.echarts.service.impl.metric;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.domain.MetricParams;
import com.nxin.chatbot.action.enums.MetricTypeEnum;
import com.nxin.chatbot.common.constants.EchartsConstant;
import com.nxin.chatbot.common.properties.MetricProperties;
import com.nxin.chatbot.common.utils.DateTimeUtils;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.MetabaseSkillsParam;
import com.nxin.chatbot.digital.service.MetabaseCategoryService;
import com.nxin.chatbot.echarts.service.impl.EchartsOptionBuilds;
import com.nxin.chatbot.echarts.service.metric.MetricEchartsService;
import com.nxin.common.utils.CommonUtils;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;
import java.time.format.DateTimeFormatter;

/**
 * @Description: 成本血缘
 * @Author: wenyongyuan
 * @Date: 2024/01/27 14:16:42
 **/
@Slf4j
@Service
public class CostLineageServiceImpl implements MetricEchartsService {

    private static final Logger logger = LoggerFactory.getLogger(CostLineageServiceImpl.class);

    @Resource(name = "metabaseCategoryServiceImpl")
    private MetabaseCategoryService<MetabaseSkillsParam> metabaseCategoryService;

    @Resource
    private MetricProperties metricProperties;


    @Override
    public JSONObject buildOption(JSONObject jsonObject) {
        JSONObject resultObj = handlerData(jsonObject);
        log.info("返回的optionData:{}", resultObj.toString());
        if (!resultObj.isEmpty()) {
            return EchartsOptionBuilds.handlerOption(resultObj, MetricTypeEnum.COST_LINEAGE.getSeriesType());
        }
        return new JSONObject();
    }

    /**
     * 根据接口返回的数据解析数据
     *
     * @param jsonObject
     * @return
     */
    private JSONObject handlerData(JSONObject jsonObject) {
        if (jsonObject.isEmpty()) {
            return jsonObject;
        }
        JSONObject resultObj = new JSONObject();
        JSONObject data = new JSONObject();
        String name = jsonObject.getString("name");
        data.put("name", name);
        data.put("collapsed", false);
        String farmName = jsonObject.getString("farmName");
        if (null == farmName) {
            farmName = "";
        }
        Double apiValue = jsonObject.getDouble("value");
        Double avg = jsonObject.getDouble("avg");
        double ratio = Math.abs((apiValue - avg) / avg);
        log.info("{}算出的比例是：{}, value:{},avg:{}", name, ratio, apiValue, avg);
        String farmValue = String.format("%s：%s", farmName, apiValue);
        String value = "";
        if (ratio > EchartsConstant.LINEAGE_WARNING_RATIO) {
            value = String.format("{name|%s}\n{rowStely1|%s}\n", name, farmValue);
        } else {
            value = String.format("{name|%s}\n{rowStely0|%s}\n", name, farmValue);
        }
        data.put("value", value);
        JSONArray children1 = jsonObject.getJSONArray("children");
        JSONArray children = getChildren(children1, farmName);
        data.put("children", children);
        resultObj.put("data", data);
        resultObj.put("title", name + MetricTypeEnum.METRIC_LINEAGE.getTitleSuffix());
        JSONArray lengthArr = new JSONArray();
        lengthArr.add(jsonObject);
        resultObj.put("widthNumber", maxLength(0, lengthArr) * EchartsConstant.LINEAGE_NODE_WIDTH_RATIO);
        resultObj.put("labelPosition", "bottom");
        resultObj.put("labelDistance", -45);
        log.info("返回的信息是：{}", resultObj.toString());
        return resultObj;
    }

    /**
     * 组装children
     *
     * @param param
     * @return
     */
    private JSONArray getChildren(JSONArray param, String farmName) {
        if (CollectionUtils.isEmpty(param)) {
            return new JSONArray();
        }
        JSONArray jsonArray = new JSONArray();
        for (Object o : param) {
            JSONObject item = new JSONObject();
            JSONObject jsonObject = JSONObject.parseObject(o.toString());
            JSONArray children = jsonObject.getJSONArray("children");
            item.put("collapsed", false);
            String name = jsonObject.getString("name");
            if (StringUtils.isBlank(name)){
                continue;
            }
            Double apiValue = jsonObject.getDouble("value");
            Double avg = jsonObject.getDouble("avg");
            double ratio = Math.abs((apiValue - avg) / avg);
            log.info("{}算出的比例是：{}, value:{},avg:{}", name, ratio, apiValue, avg);
            String farmValue = String.format("%s：%s", farmName, apiValue);
            String value = "";
            if (ratio > EchartsConstant.LINEAGE_WARNING_RATIO) {
                value = String.format("{name|%s}\n{rowStely1|%s}\n", name, farmValue);
            } else {
                value = String.format("{name|%s}\n{rowStely0|%s}\n", name, farmValue);
            }
            item.put("value", value);
            item.put("name", name);
            if (!CollectionUtils.isEmpty(children)) {
                item.put("children", getChildren(children, farmName));
            } else {
                item.put("children", new JSONArray());
            }
            jsonArray.add(item);
        }
        return jsonArray;
    }

    /**
     * 获取血缘分析的数据
     *
     * @param metricParams 参数
     * @return 数据
     */
    public JSONObject getData(MetricParams metricParams) {
        String indexId = metricParams.getIndexId();
        String groupId = metricParams.getGroupId();
        String enterpriseId = metricParams.getEnterpriseId();
        String pigFarmId = metricParams.getPigFarmId();
        try {
            if (StringUtils.isBlank(pigFarmId)) {
                JSONObject jsonObject = metabaseCategoryService.selectMetricPigFarmInfo(groupId, enterpriseId);
                if (jsonObject != null) {
                    pigFarmId = jsonObject.getString("pigFarmId");
                }
            }
            if (StringUtils.isBlank(pigFarmId)) {
                logger.error("查询成本穿透（血缘）关系，没有查询企业对应的猪场id, param:【{}】", metricParams);
                return new JSONObject();
            }
            JSONObject pd = new JSONObject();
            String startMonth = DateTimeUtils.minusMonths(2, DateTimeFormatter.ofPattern("yyyyMM"));
            String endMonth = DateTimeUtils.minusMonths(1, DateTimeFormatter.ofPattern("yyyyMM"));
            pd.put("id", indexId);
            // 测试数据 3104  年提供断奶仔猪数(PSY)
//             pd.put("id", "3104");
            pd.put("dataId", 19);
            pd.put("code", "d3");
            pd.put("pigFarm", 27);
            pd.put("catalogId", 49);
            pd.put("themeId", 7);
            pd.put("pigFarmId", pigFarmId);
            pd.put("monthStart", startMonth);
            pd.put("monthEnd", endMonth);
            // 查询血缘数据
            JSONObject lineage = metricProperties.reqLineageHttp(JSONObject.toJSONString(pd));
            logger.info("获取的成本血缘结果result：【{}】, param:【{}】", lineage.toString(), pd);
            JSONObject data = lineage.getJSONObject("data");
            if (data == null) {
                log.error("获取猪场的值为空， param:【{}】", pd);
                return new JSONObject();
            }
            return data;
        } catch (RuntimeException e) {
            logger.error("【异常】 获取成本血缘数据异常", e);
            return new JSONObject();
        }
    }

    public int maxLength(int max, JSONArray param) {
        if (param.isEmpty()) {
            return max;
        }
        for (Object datum : param) {
            JSONObject data = JSONObject.parseObject(datum.toString());
            String name = data.getString("name");
            int nameLength = CommonUtils.getLengthInUtf8Bytes(name);
            if (nameLength > max) {
                max = nameLength;
            }
            String farmValue = String.format("%s：%s", data.getString("farmName"), data.getDouble("value"));
            int valueLength = CommonUtils.getLengthInUtf8Bytes(farmValue);
            if (valueLength > max) {
                max = valueLength;
            }
            max = maxLength(max, data.getJSONArray("children"));
        }
        return max;
    }


}
