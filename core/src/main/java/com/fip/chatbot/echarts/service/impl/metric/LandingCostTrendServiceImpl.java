package com.nxin.chatbot.echarts.service.impl.metric;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.domain.MetricParams;
import com.nxin.chatbot.action.enums.MetricTypeEnum;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.MetabaseSkillsParam;
import com.nxin.chatbot.digital.service.MetabaseCategoryService;
import com.nxin.chatbot.echarts.service.impl.EchartsOptionBuilds;
import com.nxin.chatbot.echarts.service.metric.MetricEchartsService;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ObjectUtils;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * @Description: 成本趋势
 * @Author: wenyongyuan
 * @Date: 2024/1/15
 **/
@Service
@Slf4j
public class LandingCostTrendServiceImpl implements MetricEchartsService {

    private static final Logger logger = LoggerFactory.getLogger(ContributionAnalysisServiceImpl.class);

    @Resource(name = "metabaseCategoryServiceImpl")
    private MetabaseCategoryService<MetabaseSkillsParam> metabaseCategoryService;


    @Override
    public JSONObject buildOption(JSONObject jsonObject) {
        JSONObject optionData = handlerData(jsonObject);
        log.info("返回的optionData:{}", optionData);
        if (!ObjectUtils.isEmpty(optionData)) {
            // 3、 获取 template_option 补充数据
            return EchartsOptionBuilds.handlerOption(optionData, MetricTypeEnum.LOADING_COST_TREAD.getSeriesType());
        }
        return new JSONObject();
    }

    /**
     * 根据接口返回的数据解析数据
     *
     * @param jsonObject
     * @return
     */
    private static JSONObject handlerData(JSONObject jsonObject) {
        if (jsonObject.isEmpty()) {
            return jsonObject;
        }
        JSONArray data = jsonObject.getJSONArray("data");
        JSONObject res = new JSONObject();
        if (CollectionUtils.isEmpty(data)) {
            return res;
        }
        Object o = data.get(0);
        String title =MetricTypeEnum.LOADING_COST_TREAD.getTitleSuffix();
        JSONArray xData = new JSONArray(data.size());
        JSONArray yData = new JSONArray(data.size());
        for (int i = 0; i < data.size(); i++) {
            JSONObject item = data.getJSONObject(i);
            xData.add(item.getInteger("yearmonth"));
            yData.add(item.getString("pigfarm_landedCostAvg"));
        }
        res.put("title", title);
        res.put("name", "落地成本");
        res.put("xData", xData);
        res.put("yData", yData);
        return res;
    }

    /**
     * 获取落地成本历史数据
     *
     * @param metricParams 参数
     * @return 数据
     */
    public List<JSONObject> getData(MetricParams metricParams) {
        try {
            String groupId = metricParams.getGroupId();
            String enterpriseId = metricParams.getEnterpriseId();
            String pigFarmId = metricParams.getPigFarmId();
            if (StringUtils.isBlank(pigFarmId)) {
                JSONObject jsonObject = metabaseCategoryService.selectMetricPigFarmInfo(groupId, enterpriseId);
                if (jsonObject != null) {
                    pigFarmId = jsonObject.getString("pigFarmId");
                }
            }
            if (StringUtils.isBlank(pigFarmId)) {
                logger.error("查询过去几个月的落地成本，没有查询到企业对应的猪场id, param:【{}】", metricParams);
                return new ArrayList<>();
            }
            metricParams.setPigFarmId(pigFarmId);
            JSONArray jsonArray = metabaseCategoryService.selectLandingCost(metricParams);
            if (jsonArray.isEmpty()){
                log.error("查询企业的落地成本数据为空：【{}】", metricParams);
                return new ArrayList<>();
            }
            List<JSONObject> resultArr = new ArrayList<>();
            for (Object o : jsonArray) {
                JSONObject item = JSONObject.parseObject(o.toString());
                Double pigfarm_landedCostAvg = item.getDouble("pigfarm_landedCostAvg");
                if (null == pigfarm_landedCostAvg){
                    continue;
                }
                resultArr.add(item);
            }
            if (CollectionUtils.isEmpty(resultArr)){
                log.error("没有查询到落地成本数据，result:【{}】", jsonArray);
                return new ArrayList<>();
            }
            // 排序
            resultArr.sort(Comparator.comparing(x -> x.getInteger("yearmonth")));
            return resultArr;
        } catch (RuntimeException e) {
            logger.error("【异常】获取指标趋势数据异常", e);
            return new ArrayList<>();
        }

    }
}
