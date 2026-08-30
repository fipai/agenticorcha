package com.nxin.chatbot.echarts.service.impl.metric;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.domain.MetricParams;
import com.nxin.chatbot.action.enums.MetricTypeEnum;
import com.nxin.chatbot.common.properties.MetricProperties;
import com.nxin.chatbot.common.utils.DateTimeUtils;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.domain.MetabaseSkillsParam;
import com.nxin.chatbot.digital.service.MetabaseCategoryService;
import com.nxin.chatbot.echarts.service.impl.EchartsOptionBuilds;
import com.nxin.chatbot.echarts.service.metric.MetricEchartsService;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.ObjectUtils;

import jakarta.annotation.Resource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * @Description: 归因分析
 * @Author: wenyongyuan
 * @Date: 2024/1/15
 **/
@Service
@Slf4j
public class ContributionAnalysisServiceImpl implements MetricEchartsService {

    private static final Logger logger = LoggerFactory.getLogger(ContributionAnalysisServiceImpl.class);

    @Resource(name = "metabaseCategoryServiceImpl")
    private MetabaseCategoryService<MetabaseSkillsParam> metabaseCategoryService;

    @Resource
    private MetricProperties metricProperties;


    @Override
    public JSONObject buildOption(JSONObject jsonObject) {
        JSONObject optionData = handlerData(jsonObject);
        log.info("返回的optionData:{}", optionData.toString());
        if (!ObjectUtils.isEmpty(optionData)) {
            // 3、 获取 template_option 补充数据
            return EchartsOptionBuilds.handlerOption(optionData, MetricTypeEnum.METRIC_ATTRIBUTION_ANALYSIS.getSeriesType());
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
        // 先正向贡献后反向共享
        JSONArray positiveNameList = jsonObject.getJSONArray("positiveNameList");
        JSONArray positiveContributionList = jsonObject.getJSONArray("positiveContributionList");
        JSONArray negativeNameList = jsonObject.getJSONArray("negativeNameList");
        JSONArray negativeContributionList = jsonObject.getJSONArray("negativeContributionList");
        Double max = jsonObject.getDouble("max");
        JSONObject res = new JSONObject();
        res.put("title", jsonObject.getString("name")+ MetricTypeEnum.METRIC_ATTRIBUTION_ANALYSIS.getTitleSuffix());
        res.put("yAxis0", positiveNameList);
        res.put("yAxis1", negativeNameList);
        res.put("series0", positiveContributionList);
        res.put("series1", negativeContributionList);
        res.put("max", max);
        return res;
    }


    /**
     * 获取归因分析
     *
     * @param metricParams 参数
     * @return 数据
     */
    public JSONObject getData(MetricParams metricParams) {
        JSONObject resultObj = new JSONObject();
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
                logger.error("查询指标获取归因分析，没有查询企业对应的猪场id, param:【{}】", metricParams);
                return new JSONObject();
            }
            JSONObject pd = new JSONObject();
            String startMonth = DateTimeUtils.minusMonths(2, DateTimeFormatter.ofPattern("yyyyMM"));
            String endMonth = DateTimeUtils.minusMonths(1, DateTimeFormatter.ofPattern("yyyyMM"));
            pd.put("id", indexId);
            // 测试数据 3103  年产胎次(LSY)
//             pd.put("id", "3103");
            pd.put("dataId", 12);
            pd.put("code", "d3");
            pd.put("pigFarm", 8);
            pd.put("catalogId", 3);
            pd.put("themeId", 1);
            pd.put("pigFarmId", pigFarmId);
            pd.put("monthStart", startMonth);
            pd.put("monthEnd", endMonth);
            // 查询血缘数据
            JSONObject reqData = metricProperties.reqLineageAttributionAnalysisHttp(JSONObject.toJSONString(pd));
            logger.info("获取的指标归因结果：【{}】, param:【{}】", reqData, pd);
            if (reqData.isEmpty()) {
                return resultObj;
            }
            JSONArray fluctuations = reqData.getJSONArray("fluctuations");
            if (fluctuations.isEmpty()) {
                logger.error("获取的fluctuations为空，indexId：【{}】", indexId);
                return resultObj;
            }
            resultObj.put("origin", reqData.getDoubleValue("origin"));
            resultObj.put("value", reqData.getDoubleValue("value"));
            resultObj.put("diff", reqData.getDoubleValue("diff"));
            resultObj.put("percent", reqData.getDoubleValue("percent"));
            resultObj.put("name", reqData.getString("name"));
            resultObj.put("nodeValue", reqData.getString("nodeValue"));
            resultObj.put("formula", reqData.getString("formula"));
            List<Double> negativeContributionList = new ArrayList<>();
            List<String> negativeNameList = new ArrayList<>();
            List<Double> positiveContributionList = new ArrayList<>();
            List<String> positiveNameList = new ArrayList<>();

            double max = 0.00;
            for (Object fluctuation : fluctuations) {
                JSONObject jsonObject = JSONObject.parseObject(fluctuation.toString());
                String name = jsonObject.getString("name");
                double contribution = jsonObject.getDoubleValue("contribution");
                contribution = new BigDecimal(contribution).multiply(new BigDecimal(100)).setScale(2, RoundingMode.HALF_UP).doubleValue();
                if (contribution < 0) {
                    double value = jsonObject.getInteger("prev");
                    negativeContributionList.add(value);
                    negativeNameList.add(name);
                    double abs = Math.abs(value);
                    if (abs > max) {
                        max = abs;
                    }
                } else {
                    double value = jsonObject.getInteger("value");
                    positiveContributionList.add(value);
                    positiveNameList.add(name);
                    double abs = Math.abs(value);
                    if (abs > max) {
                        max = abs;
                    }
                }
            }
            // 消极的
            resultObj.put("negativeNameList", negativeNameList);
            negativeContributionList.sort(Comparator.reverseOrder());
            resultObj.put("negativeContributionList", negativeContributionList);
            // 积极的
            resultObj.put("positiveNameList", positiveNameList);
//            positiveContributionList.sort(Comparator.naturalOrder());
            positiveContributionList.sort(Comparator.reverseOrder());
            resultObj.put("positiveContributionList", positiveContributionList);
            resultObj.put("max", max);
            return resultObj;
        } catch (RuntimeException e) {
            logger.error("【异常】 获取指标归因数据异常", e);
            return resultObj;
        }
    }
}
