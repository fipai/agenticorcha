package com.nxin.chatbot.action.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.action.domain.MetricParams;
import com.nxin.chatbot.action.enums.MetricTypeEnum;
import com.nxin.chatbot.action.factory.MetricBuildOptionFactory;
import com.nxin.chatbot.action.service.DsjService;
import com.nxin.chatbot.common.constants.EchartsConstant;
import com.nxin.chatbot.common.properties.DsjApiProperties;
import com.nxin.chatbot.common.properties.DsjProperties;
import com.nxin.chatbot.common.utils.MapEchartsUtils;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.echarts.service.EchartsExportService;
import com.nxin.chatbot.echarts.service.impl.EchartsOptionBuilds;
import com.nxin.chatbot.echarts.vo.ConvertParams;
import com.nxin.chatbot.echarts.vo.TreeInfoDto;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.CommonUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import jakarta.annotation.Resource;
import java.util.*;

/**
 * 数据中台接口
 *
 * @author slj
 * @date 2023/12/18 18:05
 **/
@Service
public class DsjServiceImpl implements DsjService {

    private static final Logger logger = LoggerFactory.getLogger(DsjServiceImpl.class);

    @Resource
    private DsjApiProperties dsjApiProperties;

    @Resource
    private EchartsExportService echartsExportService;

    @Resource
    private MetricBuildOptionFactory metricBuildOptionFactory;

    @Resource
    private DsjProperties dsjProperties;



    /**
     * @param paramMap
     * @return
     */
    @Override
    public SysResult<?> getDsjData(Map<String, Object> paramMap) {
        //1、获取数据
        JSONArray res = handlerDsjData(paramMap);
        if (CollectionUtils.isEmpty(res)) {
            return SysResult.fail("未获取到数据");
        }
        //2、数据成图
        String imageUrl = "";
        try {
            imageUrl = handlerEchartsConvert(paramMap,res);
        } catch (IllegalArgumentException e) {
            logger.error("参数异常:", e);
            return SysResult.fail("参数异常"+ e.getLocalizedMessage());
        }
        if (StringUtils.isEmpty(imageUrl)) {
            return SysResult.fail("图片未生成");
        }
        //3、组合结果
        res.getJSONObject(0).put("image_link_for_llm", imageUrl);
        //4、返回数据
        return SysResult.success(res);
    }

    @Override
    public SysResult<?> getMetricLineage(MetricParams metricParams){
        JSONArray resultArr = new JSONArray();
        JSONObject resultObj = new JSONObject();
        String metricType = MetricTypeEnum.METRIC_LINEAGE.getTypeName();
        // 1、获取数据
        JSONObject jsonObject = (JSONObject) metricBuildOptionFactory.getData(metricParams, metricType);
        if (null == jsonObject || jsonObject.isEmpty()){
            logger.warn("未获取到指标血缘关系，metricParams：【{}】", metricParams);
            return SysResult.fail("未获取到数据");
        }
        //2、数据成图
        String imageUrl = "";
        try {
            JSONObject option = metricBuildOptionFactory.buildOption(jsonObject, metricType);
            ConvertParams pictureInfo = calculateWidthAndHeight(jsonObject);
            logger.info("获取pictureInfo信息：【{}】", pictureInfo);
            logger.info("返回的option:{}", option.toString());
            //2、 图片生成 返回地址
            ConvertParams convertParams = new ConvertParams();
            convertParams.setOption(option);
            Integer width = pictureInfo.getWidth();
            Integer height = pictureInfo.getHeight();
            if (height != null && width != null) {
                convertParams.setWidth(width);
                convertParams.setHeight(height);
            }
            imageUrl = echartsExportService.echartsConvert(convertParams);
        } catch (IllegalArgumentException e) {
            logger.error("参数异常:", e);
            return SysResult.fail("参数异常"+ e.getLocalizedMessage());
        }
        if (StringUtils.isEmpty(imageUrl)) {
            return SysResult.fail("图片未生成");
        }
//        //3、组合结果
        resultObj.put("image_link_for_llm",  imageUrl);
        resultObj.put("name",  jsonObject.getString("name"));
        resultObj.put("farmName",  jsonObject.getString("farmName"));
        resultObj.put("avg",  jsonObject.getDouble("avg"));
        resultObj.put("value",  jsonObject.getDouble("value"));
        resultObj.put("formula",  jsonObject.getString("formula"));
        resultObj.put("nodeValue",  jsonObject.getString("nodeValue"));
        resultArr.add(resultObj);
        return SysResult.success(resultArr);
    }

    @Override
    public SysResult<?> getMetricTread(MetricParams metricParams){
        JSONArray resultArr = new JSONArray();
        JSONObject resultObj = new JSONObject();
        String metricType = MetricTypeEnum.METRIC_TREAD.getTypeName();
        // 1、获取数据
        Object data1 = metricBuildOptionFactory.getData(metricParams, metricType);
        List<JSONObject> resultList = JSONArray.parseArray(data1.toString(), JSONObject.class);
        if (CollectionUtils.isEmpty(resultList)){
            logger.warn("未获取到指标趋势关系，metricParams：【{}】", metricParams);
            return SysResult.fail("未获取到数据");
        }
        //2、数据成图
        String imageUrl = "";
        try {
            JSONObject dataObj = new JSONObject();
            JSONArray jsonArray = new JSONArray();
            jsonArray.addAll(resultList);
            dataObj.put("data", jsonArray);
            JSONObject option = metricBuildOptionFactory.buildOption(dataObj, metricType);
            logger.info("返回的option:{}", option.toString());
            //2、 图片生成 返回地址
            ConvertParams convertParams = new ConvertParams();
            convertParams.setOption(option);
            imageUrl = echartsExportService.echartsConvert(convertParams);
        } catch (IllegalArgumentException e) {
            logger.error("参数异常:", e);
            return SysResult.fail("参数异常"+ e.getLocalizedMessage());
        }
        if (StringUtils.isEmpty(imageUrl)) {
            return SysResult.fail("图片未生成");
        }
        JSONObject jsonObject = resultList.get(0);
         //3、组合结果
        resultObj.put("image_link_for_llm",  imageUrl);
        resultObj.put("pig_farm_name", jsonObject.getString("cfull"));
        resultObj.put("metric_name",jsonObject.getString("indexName"));
        JSONArray dataArr = new JSONArray();
        for (Object o : resultList) {
            JSONObject data = new JSONObject();
            JSONObject jsonObject1 = JSONObject.parseObject(o.toString());
            data.put(jsonObject1.getString("yearMonth"), jsonObject1.getString("indValue"));
            dataArr.add(data);
        }
        resultObj.put("metric_data", JSONArray.toJSONString(dataArr));
        resultArr.add(resultObj);
        return SysResult.success(resultArr);
    }

    @Override
    public SysResult<?> getMetricAttributionAnalysis(MetricParams metricParams){
        JSONArray resultArr = new JSONArray();
        JSONObject resultObj = new JSONObject();
        String metricType  = MetricTypeEnum.METRIC_ATTRIBUTION_ANALYSIS.getTypeName();
        // 1、获取数据
        JSONObject dataObj = (JSONObject) metricBuildOptionFactory.getData(metricParams, metricType);
        if (dataObj.isEmpty()){
            logger.warn("未获取到指标归因关系，metricParams：【{}】", metricParams);
            return SysResult.fail("未获取到数据");
        }
        //2、数据成图
        String imageUrl = "";
        try {
            JSONObject option = metricBuildOptionFactory.buildOption(dataObj, metricType);
            logger.info("返回的option:{}", option.toString());
            //2、 图片生成 返回地址
            ConvertParams convertParams = new ConvertParams();
            convertParams.setOption(option);
            imageUrl = echartsExportService.echartsConvert(convertParams);
        } catch (IllegalArgumentException e) {
            logger.error("参数异常:", e);
            return SysResult.fail("参数异常"+ e.getLocalizedMessage());
        }
        if (StringUtils.isEmpty(imageUrl)) {
            return SysResult.fail("图片未生成");
        }
       //3、组合结果
        resultObj.put("image_link_for_llm",  imageUrl);
        resultObj.put("value",  dataObj.getDoubleValue("value"));
        resultObj.put("name",  dataObj.getString("name"));
        resultObj.put("formula",  dataObj.getString("formula"));
        resultObj.put("nodeValue",  dataObj.getString("nodeValue"));
        resultArr.add(resultObj);
        return SysResult.success(resultArr);
    }

    @Override
    public SysResult<?> getLandingCostTread(MetricParams metricParams){
        JSONArray resultArr = new JSONArray();
        JSONObject resultObj = new JSONObject();
        String metricType = MetricTypeEnum.LOADING_COST_TREAD.getTypeName();
        // 1、获取数据
        Object data1 = metricBuildOptionFactory.getData(metricParams, metricType);
        List<JSONObject> resultList = JSONArray.parseArray(data1.toString(), JSONObject.class);
        if (CollectionUtils.isEmpty(resultList)){
            logger.warn("未获取到猪场落地成本数据，metricParams：【{}】", metricParams);
            return SysResult.fail("未获取到数据");
        }
        //2、数据成图
        String imageUrl = "";
        try {
            JSONObject dataObj = new JSONObject();
            JSONArray jsonArray = new JSONArray();
            jsonArray.addAll(resultList);
            dataObj.put("data", jsonArray);
            JSONObject option = metricBuildOptionFactory.buildOption(dataObj, metricType);
            logger.info("返回的option:{}", option.toString());
            //2、 图片生成 返回地址
            ConvertParams convertParams = new ConvertParams();
            convertParams.setOption(option);
            imageUrl = echartsExportService.echartsConvert(convertParams);
        } catch (IllegalArgumentException e) {
            logger.error("参数异常:", e);
            return SysResult.fail("参数异常"+ e.getLocalizedMessage());
        }
        if (StringUtils.isEmpty(imageUrl)) {
            return SysResult.fail("图片未生成");
        }
        JSONObject jsonObject = resultList.get(0);
        //3、组合结果
        resultObj.put("image_link_for_llm",  imageUrl);
        resultObj.put("pig_farm_name", jsonObject.getString("pigfarmname"));
        resultObj.put("enterprise_name",jsonObject.getString("enterprisename"));
        JSONArray dataArr = new JSONArray();
        for (Object o : resultList) {
            JSONObject data = new JSONObject();
            JSONObject jsonObject1 = JSONObject.parseObject(o.toString());
            data.put(jsonObject1.getString("yearmonth"), jsonObject1.getString("pigfarm_landedCostAvg"));
            dataArr.add(data);
        }
        resultObj.put("landing_cost_data", JSONArray.toJSONString(dataArr));
        resultArr.add(resultObj);
        return SysResult.success(resultArr);
    }


    @Override
    public SysResult<?> getCostLineage(MetricParams metricParams){
        JSONArray resultArr = new JSONArray();
        JSONObject resultObj = new JSONObject();
        String metricType = MetricTypeEnum.COST_LINEAGE.getTypeName();
        // 1、获取数据
        JSONObject jsonObject = (JSONObject) metricBuildOptionFactory.getData(metricParams, metricType);
        if (null == jsonObject || jsonObject.isEmpty()){
            logger.warn("未获取成本血缘关系，metricParams：【{}】", metricParams);
            return SysResult.fail("未获取到数据");
        }
        //2、数据成图
        String imageUrl = "";
        try {
            JSONObject option = metricBuildOptionFactory.buildOption(jsonObject, metricType);
            jsonObject.put("type", 1);
            ConvertParams pictureInfo = calculateWidthAndHeight(jsonObject);
            logger.info("获取pictureInfo信息：【{}】", pictureInfo);
            logger.info("返回的option:{}", option.toString());
            //2、 图片生成 返回地址
            ConvertParams convertParams = new ConvertParams();
            convertParams.setOption(option);
            Integer width = pictureInfo.getWidth();
            Integer height = pictureInfo.getHeight();
            if (height != null && width != null) {
                convertParams.setWidth(width);
                convertParams.setHeight(height);
            }
            imageUrl = echartsExportService.echartsConvert(convertParams);
        } catch (IllegalArgumentException e) {
            logger.error("参数异常:", e);
            return SysResult.fail("参数异常"+ e.getLocalizedMessage());
        }
        if (StringUtils.isEmpty(imageUrl)) {
            return SysResult.fail("图片未生成");
        }
//        //3、组合结果
        resultObj.put("image_link_for_llm",  imageUrl);
        resultObj.put("name",  jsonObject.getString("name"));
        resultObj.put("farmName",  jsonObject.getString("farmName"));
        resultObj.put("avg",  jsonObject.getDouble("avg"));
        resultObj.put("value",  jsonObject.getDouble("value"));
        resultObj.put("formula",  jsonObject.getString("formula"));
        resultObj.put("nodeValue",  jsonObject.getString("nodeValue"));
        resultArr.add(resultObj);
        return SysResult.success(resultArr);
    }

    @Override
    public SysResult<?> getCostTread(MetricParams metricParams){
        JSONArray resultArr = new JSONArray();
        JSONObject resultObj = new JSONObject();
        String metricType = MetricTypeEnum.COST_TREAD.getTypeName();
        // 1、获取数据
        Object data1 = metricBuildOptionFactory.getData(metricParams, metricType);
        List<JSONObject> resultList = JSONArray.parseArray(data1.toString(), JSONObject.class);
        if (CollectionUtils.isEmpty(resultList)){
            logger.warn("未获取到成本趋势关系，metricParams：【{}】", metricParams);
            return SysResult.fail("未获取到数据");
        }
        //2、数据成图
        String imageUrl = "";
        try {
            JSONObject dataObj = new JSONObject();
            JSONArray jsonArray = new JSONArray();
            jsonArray.addAll(resultList);
            dataObj.put("data", jsonArray);
            JSONObject option = metricBuildOptionFactory.buildOption(dataObj, metricType);
            logger.info("返回的option:{}", option.toString());
            //2、 图片生成 返回地址
            ConvertParams convertParams = new ConvertParams();
            convertParams.setOption(option);
            imageUrl = echartsExportService.echartsConvert(convertParams);
        } catch (IllegalArgumentException e) {
            logger.error("参数异常:", e);
            return SysResult.fail("参数异常"+ e.getLocalizedMessage());
        }
        if (StringUtils.isEmpty(imageUrl)) {
            return SysResult.fail("图片未生成");
        }
        JSONObject jsonObject = resultList.get(0);
        //3、组合结果
        resultObj.put("image_link_for_llm",  imageUrl);
        resultObj.put("pig_farm_name", jsonObject.getString("cfull"));
        resultObj.put("cost_name",jsonObject.getString("indexName"));
        JSONArray dataArr = new JSONArray();
        for (Object o : resultList) {
            JSONObject data = new JSONObject();
            JSONObject jsonObject1 = JSONObject.parseObject(o.toString());
            data.put(jsonObject1.getString("yearMonth"), jsonObject1.getString("indValue"));
            dataArr.add(data);
        }
        resultObj.put("cost_data", JSONArray.toJSONString(dataArr));
        resultArr.add(resultObj);
        return SysResult.success(resultArr);
    }

    @Override
    public JSONObject getPigIllnessDistribution(String illnessName) {
        // 组合结果
        JSONObject resultObj = new JSONObject();
        resultObj.put("image_link_for_llm", "");
        resultObj.put("illness_data", new ArrayList<>());
        JSONArray data = this.getPigIllnessIndex(illnessName);
        List<JSONObject> dataList;
        if (null == data || data.isEmpty()) {
            logger.warn("暂未查询猪病指数数据！");
            return resultObj;
        }
        dataList = data.stream().map((item) -> {
            JSONObject itemObj = new JSONObject();
            JSONObject jsonObject = JSONObject.parseObject(item.toString());
            itemObj.put("name", jsonObject.getString("cprovince"));
            itemObj.put("value", jsonObject.getDoubleValue("rate"));
            return itemObj;
        }).filter((item) ->StringUtils.isNotBlank(item.getString("name"))).toList();
        JSONObject params = new JSONObject();
        params.put("data", dataList);
        params.put("name", illnessName);
        params.put("title", illnessName+"区域分布");
        // 处理option data
        JSONObject optionData = MapEchartsUtils.handlerDataOfMap(params);
        // 生成option
        JSONObject option = MapEchartsUtils.handleMapOption(optionData);
        logger.info("getPigIllnessDistribution() 生成的option:[{}]", option.toString());
        //2、数据成图
        String imageUrl = "";
        try {
            ConvertParams convertParams = new ConvertParams();
            convertParams.setOption(option);
            convertParams.setWidth(600);
            convertParams.setHeight(700);
            imageUrl = echartsExportService.echartsConvert(convertParams);
        } catch (IllegalArgumentException e) {
            logger.error("getPigIllnessDistribution() 异常:", e);
            return resultObj;
        }
        // 组合结果
        resultObj.put("image_link_for_llm", imageUrl);
        resultObj.put("illness_data", dataList);
        return resultObj;
    }

    @Override
    public JSONArray getPigIllnessDistributionArr(String illnessName) {
        JSONObject pigIllnessDistribution = this.getPigIllnessDistribution(illnessName);
        JSONArray jsonArray = pigIllnessDistribution.getJSONArray("illness_data");
        if (null == jsonArray || jsonArray.isEmpty()){
            pigIllnessDistribution.put("illness_data",  new JSONArray().toString());
        }else {
            pigIllnessDistribution.put("illness_data", jsonArray.toString());
        }
        JSONArray resultArr = new JSONArray();
        resultArr.add(pigIllnessDistribution);
        return resultArr;
    }

    @Override
    public JSONArray getPigIllnessIndex(String illnessName){
        JSONObject p1 = new JSONObject(4);
        p1.put("guid", "ec90036d-1285-11ef-b8cb-9c37f40edd04");
        p1.put("type", "11");
        p1.put("disease_name", illnessName);
        return dsjApiProperties.getArrayData(p1.toString(), 10000);
    }

    @Override
    public JSONObject getPigFarmAddress(String pigFarmId) {
        JSONObject p1 = new JSONObject(4);
        p1.put("guid", "499e88be-4af9-11ef-b8cb-9c37f40edd04");
        p1.put("type", "11");
        p1.put("pigFarmId", pigFarmId);
        JSONArray arrayData = dsjApiProperties.getArrayData(p1.toString(), 10000);
        if (arrayData.isEmpty()) {
            return new JSONObject();
        }
        return arrayData.getJSONObject(0);
    }

    @Override
    public JSONArray getPigAlarmTotalOfIOT(String pigFarmId) {
        JSONObject p1 = new JSONObject(3);
        p1.put("guid", "222a254a-4b27-11ef-b8cb-9c37f40edd04");
        p1.put("type", "11");
        p1.put("pigFarmId", pigFarmId);
        return dsjApiProperties.getArrayData(p1.toString(), 10000);
    }



    @Override
    public JSONArray getExceptionDetailByTypeName(String pigFarmId, String warningTypeName) {
        JSONObject p1 = new JSONObject(4);
        p1.put("guid", "feffcdb5-4d79-11ef-b8cb-9c37f40edd04");
        p1.put("type", "11");
        p1.put("pigFarmId", pigFarmId);
        p1.put("warningTypeName", warningTypeName);
        return dsjApiProperties.getArrayData(p1.toString(), 10000);
    }

    /**
     * ## 1、获取数据
     * @param paramMap 参数
     * @return 数据
     */
    private JSONArray handlerDsjData(Map<String, Object> paramMap) {
        return dsjApiProperties.getArrayData(JSON.toJSONString(paramMap),10L);
    }

    /**
     * ## 2、图片生成
     * @param paramMap 参数
     * @param array 数据
     * @return imageUrl
     */
    private String handlerEchartsConvert(Map<String, Object> paramMap, JSONArray array) {
        //1、 根据 echarts_template 配置option
        JSONObject option = EchartsOptionBuilds.buildOption(paramMap, array);
        if (option.isEmpty()) {
            logger.info("组合option为空! 参数：{}, 数据：{}", paramMap, array);
            return "";
        }
        //2、 图片生成 返回地址
        ConvertParams convertParams = new ConvertParams();
        convertParams.setOption(option);
        if (paramMap.containsKey("width") && Integer.parseInt(paramMap.get("width").toString()) > 1000) {
            convertParams.setWidth(Integer.parseInt(paramMap.get("width").toString()));
        }
        if (paramMap.containsKey("height") && Integer.parseInt(paramMap.get("height").toString()) > 562) {
            convertParams.setHeight(Integer.parseInt(paramMap.get("height").toString()));
        }
        return echartsExportService.echartsConvert(convertParams);
    }

    /**
     * 计算画布长度和宽度
     * @param jsonObject
     * @return
     */
    private ConvertParams calculateWidthAndHeight(JSONObject jsonObject){
        double ratio = 1.77;
        ConvertParams convertParams = new ConvertParams();
        TreeInfoDto treeInfoDto = new TreeInfoDto();
        JSONArray jsonArray = new JSONArray();
        jsonArray.add(jsonObject);
        treeInfoDto = maxLength(treeInfoDto, jsonArray);
        int maxLength = treeInfoDto.getMaxLength();
        int nodeSize = treeInfoDto.getNodeSize();
        logger.info("计算画布长度和宽度， maxLength:【{}】, nodeSize:【{}】", maxLength, nodeSize);
        String formula = jsonObject.getString("formula");
        // =的数量+1即层级
        int leave = CommonUtils.countStr(formula, "=") + 1;
        int width = convertParams.getWidth();
        int height = convertParams.getHeight();
        double total = maxLength * nodeSize * EchartsConstant.LINEAGE_NODE_WIDTH_RATIO;
        Integer type = jsonObject.getInteger("type");
        // 竖版
        if (type!= null && type == 1){
            // 初始的left+right
            int initWidth = 140 + 160;
            if (leave  == 1){
                width =  0;
            } else {
                total = maxLength * EchartsConstant.LINEAGE_NODE_WIDTH_RATIO * (leave-1) * 1.2;
                width  = (int)(total * 2);
                if (width < 100){
                    width = 100;
                }
            }
            height =  (int)(nodeSize * 24 * 3.5);
            if (height < 170){
                height = 170;
            }
            convertParams.setWidth(width + initWidth);
            convertParams.setHeight(height);
        } else {
            if (total > 3000){
                width = (int) (total * 0.9);
            }else if (leave > 3 || total > 1500 ){
                width = 1700;
            } else if (leave == 2 && total < 600){
                width = 600;
            } else if (leave == 3 && total < 1000){
                width  = 780;
            }
            convertParams.setWidth(width);
            convertParams.setHeight((int) (width / ratio));
        }
        return convertParams;
    }

    public TreeInfoDto maxLength(TreeInfoDto treeInfoDto, JSONArray param) {
        if (param.isEmpty()) {
            return treeInfoDto;
        }
        for (Object datum : param) {
            int max = treeInfoDto.getMaxLength();
            int nodeSize = treeInfoDto.getNodeSize();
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
            nodeSize = nodeSize + 1;
            treeInfoDto.setMaxLength(max);
            treeInfoDto.setNodeSize(nodeSize);
            treeInfoDto = maxLength(treeInfoDto, data.getJSONArray("children"));
        }
        return treeInfoDto;
    }










}
