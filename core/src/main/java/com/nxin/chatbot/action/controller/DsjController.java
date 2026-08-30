package com.nxin.chatbot.action.controller;

import com.nxin.chatbot.action.domain.MetricParams;
import com.nxin.chatbot.action.service.DsjService;
import com.nxin.chatbot.action.service.PigFarmAlarmMsgService;
import com.nxin.chatbot.common.base.BaseController;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.llm.domain.AlarmMessageParams;
import com.nxin.common.entity.SysResult;
import com.nxin.common.enums.ExceptionCodeEnum;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.Marker;
import org.slf4j.MarkerFactory;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;

/**
 * 数据中台接口管理
 *
 * @author slj
 * @date 2023/12/18 16:09
 **/
@RestController
@RequestMapping("/api/dsj/v1/")
public class DsjController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(DsjController.class);

    private final Marker marker = MarkerFactory.getMarker(DsjController.class.getName());

    @Resource
    private DsjService dsjService;

    @Resource
    private PigFarmAlarmMsgService pigFarmAlarmMsgService;

    /**
     * 1、 通用数据接口封装
     * @param request request
     * @param guid guid
     * @return 数据+图
     */
    @ResponseBody
    @RequestMapping(value = "{guid}/data")
    public SysResult<?> getCustomsReportsData(HttpServletRequest request, @PathVariable("guid") String guid) {

        try {
            //参数获取1
            Map<String, Object> paramMap = getParameterRequest(request);
            //guid参数为空
            if (StringUtils.isEmpty(guid)) {
                return SysResult.fail("参数异常");
            }
            paramMap.put("guid", guid);

            SysResult<?> result = dsjService.getDsjData(paramMap);

            if (result == null || result.getCode() != 0) {
                logger.error(marker, "调用接口返回异常");
            }
            return result;
        } catch (Exception e) {
            logger.error(marker, "调用接口返回异常", e);
            return SysResult.fail("参数异常");
        }
    }


    /**
     * 发送预警消息
     * @param params 参数
     * @return 结果
     */
    @PostMapping("pigFarm/alarm/send")
    public SysResult<?> sendFarmAlarm(@RequestBody AlarmMessageParams params) {
        logger.info("发送预警信息，请求参数：【{}】", params);
        String enterpriseId = params.getEnterpriseId();
        if (StringUtils.isBlank(enterpriseId)){
            logger.warn("发送预警信息， 企业Id参数为空：【{}】", params);
            return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getCode(), ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getDesc());
        }
        String pigFarmId = params.getPigFarmId();
        if (StringUtils.isBlank(pigFarmId)){
            String groupId = params.getGroupId();
            if (StringUtils.isBlank(enterpriseId) || StringUtils.isBlank(groupId)) {
                logger.warn("发送预警信息，没有传递猪场id, 集团和企业Id参数为空：【{}】", params);
                return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getCode(), ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getDesc());
            }
        }
        return pigFarmAlarmMsgService.sendAlarmMessage(params);
    }

    /**
     * 获取生产提升并转工作任务
     * @param params
     * @return
     */
    @PostMapping("pig-farm/product-prompt/task")
    public SysResult<?> getProductPromptAndCreateTask(@RequestBody AlarmMessageParams params) {
        logger.info("获取生产提示并创建任务，请求参数：【{}】", params);
        String enterpriseId = params.getEnterpriseId();
        if (StringUtils.isBlank(enterpriseId)){
            logger.warn("获取生产提示并创建任务， 企业Id参数为空：【{}】", params);
            return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getCode(), ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getDesc());
        }
        String pigFarmId = params.getPigFarmId();
        if (StringUtils.isBlank(pigFarmId)){
            String groupId = params.getGroupId();
            if (StringUtils.isBlank(enterpriseId) || StringUtils.isBlank(groupId)) {
                logger.warn("获取生产提示并创建任务，没有传递猪场id, 集团和企业Id参数为空：【{}】", params);
                return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getCode(), ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getDesc());
            }
        }
        return pigFarmAlarmMsgService.getProductPromptAndCreateTask(params);
    }

    /**
     * 指标血缘分析
     * @param metricParams 指标参数
     * @return 数据
     */
    @RequestMapping(value = "metric/lineage")
    public SysResult<?> metricLineage( @RequestBody MetricParams metricParams) {
        logger.info("查询指标血缘：【{}】", metricParams);
        String indexId = metricParams.getIndexId();
        if (StringUtils.isBlank(indexId)){
            logger.warn("指标Id为空，param:【{}】", metricParams);
            return SysResult.fail("请输入指标Id！");
        }
        String pigFarmId = metricParams.getPigFarmId();
        if (StringUtils.isBlank(pigFarmId)){
            String groupId = metricParams.getGroupId();
            String enterpriseId = metricParams.getEnterpriseId();
            if (StringUtils.isBlank(enterpriseId) || StringUtils.isBlank(groupId)) {
                logger.warn("查询指标血缘，没有传递猪场id, 集团和企业Id参数为空：【{}】", metricParams);
                return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getCode(), ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getDesc());
            }
        }
        return dsjService.getMetricLineage(metricParams);
    }

    /**
     * 指标趋势（历史数据）
     * @param metricParams 参数
     * @return 数据
     */
    @RequestMapping(value = "metric/trend")
    public SysResult<?> metricTrend(@RequestBody MetricParams metricParams) {
        logger.info("查询指标趋势：【{}】", metricParams);
        String metricId = metricParams.getIndexId();
        if (StringUtils.isBlank(metricId)){
            logger.warn("指标Id为空，param:【{}】", metricParams);
            return SysResult.fail("请输入指标Id！");
        }
        String pigFarmId = metricParams.getPigFarmId();
        if (StringUtils.isBlank(pigFarmId)){
            String groupId = metricParams.getGroupId();
            String enterpriseId = metricParams.getEnterpriseId();
            if (StringUtils.isBlank(enterpriseId) || StringUtils.isBlank(groupId)) {
                logger.warn("查询指标趋势，没有传递猪场id, 集团和企业Id参数为空：【{}】", metricParams);
                return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getCode(), ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getDesc());
            }
        }
        return dsjService.getMetricTread(metricParams);
    }

    /**
     * 指标归因分析
     * @param metricParams 参数
     * @return 数据
     */
    @RequestMapping(value = "metric/attribution-analysis")
    public SysResult<?> metricAttributionAnalysis(@RequestBody MetricParams metricParams) {
        logger.info("查询指标归因分析：【{}】", metricParams);
        String indexId = metricParams.getIndexId();
        if (StringUtils.isBlank(indexId)){
            logger.warn("指标Id为空，param:【{}】", metricParams);
            return SysResult.fail("请输入指标Id！");
        }
        String pigFarmId = metricParams.getPigFarmId();
        if (StringUtils.isBlank(pigFarmId)){
            String groupId = metricParams.getGroupId();
            String enterpriseId = metricParams.getEnterpriseId();
            if (StringUtils.isBlank(enterpriseId) || StringUtils.isBlank(groupId)) {
                logger.warn("查询指标归因分析，没有传递猪场id, 集团和企业Id参数为空：【{}】", metricParams);
                return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getCode(), ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getDesc());
            }
        }
        return dsjService.getMetricAttributionAnalysis(metricParams);
    }


    /**
     * 仔猪落地成本历史(下面有全的成本历史 这个暂时废弃)
     * @param request
     * @param metricParams
     * @return
     */
    @Deprecated
    @RequestMapping(value = "landing/cost/tread")
    public SysResult<?> landingCostTread(HttpServletRequest request, @RequestBody MetricParams metricParams) {
        logger.info("查询猪场落地成本：【{}】", metricParams);
        String pigFarmId = metricParams.getPigFarmId();
        if (StringUtils.isBlank(pigFarmId)){
            String groupId = metricParams.getGroupId();
            String enterpriseId = metricParams.getEnterpriseId();
            if (StringUtils.isBlank(enterpriseId) || StringUtils.isBlank(groupId)) {
                logger.warn("查询猪场落地成本，没有传递猪场id, 集团和企业Id参数为空：【{}】", metricParams);
                return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getCode(), ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getDesc());
            }
        }
        return dsjService.getLandingCostTread(metricParams);
    }


    /**
     * 成本血缘分析
     * @param request      request
     * @param metricParams metricParams
     * @return 成本血缘分析
     */
    @RequestMapping(value = "cost/lineage")
    public SysResult<?> costLineage(HttpServletRequest request, @RequestBody MetricParams metricParams) {
        logger.info("成本血缘：【{}】", metricParams);
        String indexId = metricParams.getIndexId();
        if (StringUtils.isBlank(indexId)){
            logger.warn("指标Id为空，param:【{}】", metricParams);
            return SysResult.fail("请输入指标Id！");
        }
        String pigFarmId = metricParams.getPigFarmId();
        if (StringUtils.isBlank(pigFarmId)){
            String groupId = metricParams.getGroupId();
            String enterpriseId = metricParams.getEnterpriseId();
            if (StringUtils.isBlank(enterpriseId) || StringUtils.isBlank(groupId)) {
                logger.warn("查询指标血缘，没有传递猪场id, 集团和企业Id参数为空：【{}】", metricParams);
                return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getCode(), ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getDesc());
            }
        }
        return dsjService.getCostLineage(metricParams);
    }

    /**
     * 成本血缘分析（指定指标id）
     * @param request
     * @param indexId
     * @param metricParams
     * @return
     */
    @RequestMapping(value = "cost/lineage/{indexId}")
    public SysResult<?> costLineage(HttpServletRequest request, @PathVariable("indexId") String indexId, @RequestBody MetricParams metricParams) {
        logger.info("成本血缘：【{}】", metricParams);
        metricParams.setIndexId(indexId);
        if (StringUtils.isBlank(indexId)){
            logger.warn("指标Id为空，param:【{}】", metricParams);
            return SysResult.fail("请输入指标Id！");
        }
        String pigFarmId = metricParams.getPigFarmId();
        if (StringUtils.isBlank(pigFarmId)){
            String groupId = metricParams.getGroupId();
            String enterpriseId = metricParams.getEnterpriseId();
            if (StringUtils.isBlank(enterpriseId) || StringUtils.isBlank(groupId)) {
                logger.warn("查询指标血缘，没有传递猪场id, 集团和企业Id参数为空：【{}】", metricParams);
                return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getCode(), ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getDesc());
            }
        }
        return dsjService.getCostLineage(metricParams);
    }

    /**
     * 成本趋势（历史数据）
     * @param request
     * @param metricParams
     * @return
     */
    @RequestMapping(value = "cost/trend")
    public SysResult<?> costTrend(HttpServletRequest request, @RequestBody MetricParams metricParams) {
        logger.info("查询成本趋势：【{}】", metricParams);
        String metricId = metricParams.getIndexId();
        if (StringUtils.isBlank(metricId)){
            logger.warn("指标Id为空，param:【{}】", metricParams);
            return SysResult.fail("请输入指标Id！");
        }
        String pigFarmId = metricParams.getPigFarmId();
        if (StringUtils.isBlank(pigFarmId)){
            String groupId = metricParams.getGroupId();
            String enterpriseId = metricParams.getEnterpriseId();
            if (StringUtils.isBlank(enterpriseId) || StringUtils.isBlank(groupId)) {
                logger.warn("查询成本趋势，没有传递猪场id, 集团和企业Id参数为空：【{}】", metricParams);
                return SysResult.fail(ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getCode(), ExceptionCodeEnum.REQUIRE_GROUP_AND_ENTERPRISE.getDesc());
            }
        }
        return dsjService.getCostTread(metricParams);
    }

    /**
     * 猪病分布并成图
     * @param request
     * @param metricParams
     * @return
     */
    @RequestMapping(value = "pigIllness/distribution")
    public SysResult<?> pigIllnessDistribution(HttpServletRequest request, @RequestBody MetricParams metricParams) {
        logger.info("查询猪病分布：【{}】", metricParams);
        String illnessName = metricParams.getIllnessName();
        if (StringUtils.isBlank(illnessName)) {
            illnessName = "猪链球菌病";
        }
        return SysResult.success(dsjService.getPigIllnessDistribution(illnessName));
    }

    /**
     * 猪病分布并成图(返回[] 适配大模型)
     * @param request
     * @param metricParams
     * @return
     */
    @RequestMapping(value = "pigIllness/distribution/arr")
    public SysResult<?> pigIllnessDistributionArr(HttpServletRequest request, @RequestBody MetricParams metricParams) {
        logger.info("查询猪病分布：【{}】", metricParams);
        String illnessName = metricParams.getIllnessName();
        if (StringUtils.isBlank(illnessName)) {
            illnessName = "猪链球菌病";
        }
        return SysResult.success(dsjService.getPigIllnessDistributionArr(illnessName));
    }


}
