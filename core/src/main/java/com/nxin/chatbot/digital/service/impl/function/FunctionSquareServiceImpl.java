package com.nxin.chatbot.digital.service.impl.function;

import cn.hutool.core.collection.CollUtil;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.business.SceneUtils;
import com.nxin.chatbot.digital.dao.*;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.SkillProperty;
import com.nxin.chatbot.digital.domain.function.ActivationRecord;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.HomepageFunction;
import com.nxin.chatbot.digital.domain.param.FunctionPropertyParam;
import com.nxin.chatbot.digital.domain.param.FunctionSquareParam;
import com.nxin.chatbot.digital.service.function.FunctionSquareService;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import com.nxin.chatbot.system.dao.SysDictDataDao;
import com.nxin.chatbot.system.domain.SysDictData;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * @Description: 技能广场
 * @Author: wenyongyuan
 * @Date: 2025/11/10
 **/
@Service
@Slf4j
public class FunctionSquareServiceImpl implements FunctionSquareService {

    @Resource
    private SysDictDataDao sysDictDataDao;
    @Resource
    private SquareDetailDao squareDetailDao;
    @Resource
    private ActivationRecordDao activationRecordDao;
    @Resource
    private FunctionDetailDao functionDetailDao;
    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private SkillPropertyDao skillPropertyDao;
    @Resource
    private HomepageFunctionDao homepageFunctionDao;

    /**
     * 首页功能分类和业务分类
     */
    private static final int HOMEPAGE_FUNCTION_TAB = 1;
    private static final int BUSINESS_TYPE_TAB = 2;



    @Override
    public List<SysDictData> selectSquareTypeList(Integer tab) {
        // 这里不能直接去查询所有分类，要根据配置情况获取
        if (null == tab){
            tab = BUSINESS_TYPE_TAB;
        }
        if (tab == BUSINESS_TYPE_TAB){
            return sysDictDataDao.selectSquareBusinessTypeList();
        }
        return selectSquareHomepageFunctionType();
    }

    @NotNull
    private List<SysDictData> selectSquareHomepageFunctionType() {
        List<HomepageFunction> homepageFunctions = homepageFunctionDao.selectSquareTypeList();
        if (CollectionUtils.isEmpty(homepageFunctions)){
            return new ArrayList<>();
        }
        return homepageFunctions.stream().map(item -> {
            SysDictData data = new SysDictData();
            data.setDictValue(item.getCode());
            data.setDictLabel(item.getName());
            data.setDictCode(item.getId());
            return data;
        }).collect(Collectors.toList());
    }

    @Override
    public SysResult<?> getFunctionSquareHomePageOfBusinessType(FunctionSquareParam param) {
        List<JSONObject> result = new ArrayList<>();
        // 查询所有的分类更简单
        List<SysDictData> businessTypeList = getSquareAllBusinessType();
        if (CollectionUtils.isEmpty(businessTypeList)){
            return SysResult.success(result);
        }
        Map<String, String> businessTypeMap = businessTypeList.stream().collect(Collectors.toMap(SysDictData::getDictValue, SysDictData::getDictLabel));
        List<String> businessTypeCodeList = businessTypeList.stream().map(SysDictData::getDictValue).distinct().collect(Collectors.toList());
        // 查询首页数据
        Boolean isFarm = param.getIsFarm();
        List<FunctionDetailVo> functionDetailVos = squareDetailDao.selectSquareHomePageOfBusinessType(isFarm, businessTypeCodeList);
        if (CollectionUtils.isEmpty(functionDetailVos)){
            return SysResult.success(result);
        }
        Long enterpriseId = param.getEnterpriseId();
        // 处理功能购买情况
        functionDetailVos = handleActivationResult(enterpriseId, functionDetailVos);
        Map<String, List<FunctionDetailVo>> dataMap = functionDetailVos.stream().collect(Collectors.groupingBy(FunctionDetailVo::getBusinessTypeCode));
        for (Map.Entry<String, List<FunctionDetailVo>> entry : dataMap.entrySet()) {
            JSONObject item = new JSONObject();
            String key = entry.getKey();
            String s = businessTypeMap.get(key);
            if (StringUtils.isBlank(s)){
                log.warn("businessTypeCode:{} not found businessTypeName", key);
                continue;
            }
            item.put("businessTypeName", s);
            item.put("data", entry.getValue());
            result.add(item);
        }
        return SysResult.success(result);
    }
    @Override
    public SysResult<?> getFunctionSquareHomePageByTab(Integer tab, FunctionSquareParam param) {
        if (null == tab){
            tab = BUSINESS_TYPE_TAB;
        }
        if (tab == BUSINESS_TYPE_TAB) {
            log.info("getFunctionSquareHomePageByTab() tab:[{}]", tab);
            return getFunctionSquareHomePageOfBusinessType(param);
        } else if (tab == HOMEPAGE_FUNCTION_TAB) {
            return getFunctionSquareHomePageOfHomepageFunction(param);
        } else {
            log.warn("getFunctionSquareHomePageByTab() tab:[{}] not support", tab);
            return SysResult.fail("不支持的tab查询");
        }
    }

    public SysResult<?> getFunctionSquareHomePageOfHomepageFunction(FunctionSquareParam param) {
        List<JSONObject> result = new ArrayList<>();
        // 查询首页数据
        Boolean isFarm = param.getIsFarm();
        List<FunctionDetailVo> functionDetailVos = squareDetailDao.selectSquareHomePageOfHomepageFunction(isFarm);
        if (CollectionUtils.isEmpty(functionDetailVos)){
            return SysResult.success(result);
        }
        Long enterpriseId = param.getEnterpriseId();
        // 查询功能购买情况
        functionDetailVos = handleActivationResult(enterpriseId, functionDetailVos);
        Map<String, List<FunctionDetailVo>> dataMap = functionDetailVos.stream().collect(Collectors.groupingBy(FunctionDetailVo::getBusinessTypeName));
        for (Map.Entry<String, List<FunctionDetailVo>> entry : dataMap.entrySet()) {
            JSONObject item = new JSONObject();
            String key = entry.getKey();
            item.put("businessTypeName", key);
            item.put("data", entry.getValue());
            result.add(item);
        }
        return SysResult.success(result);
    }


    private List<FunctionDetailVo> handleActivationResult(Long enterpriseId, List<FunctionDetailVo> functionDetailVos) {
        if (!CollectionUtils.isEmpty(functionDetailVos) && enterpriseId != null) {
            // 只有功能需要开通，技能默认开通
            List<FunctionDetailVo> functionList = functionDetailVos.stream().filter(it -> it.getType() == 1).toList();
            List<Long> functionIdList = functionList.stream().map(FunctionDetail::getId).toList();
            // 查询开通记录
            if (!CollectionUtils.isEmpty(functionList)) {
                List<ActivationRecord> activationRecordList = activationRecordDao.selectByFunctionIdList(enterpriseId, functionIdList);
                Map<Long, Boolean> activationMap = new HashMap<>();
                // 开通的
                if (!CollectionUtils.isEmpty(activationRecordList)) {
                    for (ActivationRecord activationRecord : activationRecordList) {
                        Boolean status = activationRecord.getStatus();
                        if (status != null && status) {
                            activationMap.put(activationRecord.getFunctionId(), true);
                            continue;
                        }
                    }
                }
                functionDetailVos.forEach(it -> {
                            Boolean b = activationMap.get(it.getId());
                            if (b != null && b) {
                                it.setSelected(true);
                            } else if (it.getType() == 2) {
                                it.setSelected(true);
                            } else it.setSelected(it.getType() == 1 && it.getFreeUse() != null && it.getFreeUse());
                        }
                );
            }
        }
        if (CollectionUtils.isEmpty(functionDetailVos)) {
            return functionDetailVos;
        }
        // 先已选中的，然后再按照顺序排列
        functionDetailVos = functionDetailVos.stream().sorted(Comparator.comparing(FunctionDetailVo::isSelected).reversed()
                .thenComparing(FunctionDetailVo::getOrder, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
        return functionDetailVos;
    }

    /**
     * 获取所有分类
     * @return
     */
    private List<SysDictData> getSquareAllBusinessType() {
        SysDictData dictData = new SysDictData();
        dictData.setDictType("function_business_type");
        dictData.setStatus(true);
        //TODO 从缓存中获取
        return sysDictDataDao.selectDictDataList(dictData);
    }

    @Override
    public JSONObject getFunctionSquarePageInfo(Integer tab, FunctionSquareParam param) {
        if (null == tab) {
            tab = BUSINESS_TYPE_TAB;
        }
        if (tab == BUSINESS_TYPE_TAB) {
            return getFunctionSquarePageInfoOfBusinessType(param, false);
        }
        return getFunctionSquarePageInfoOfHomepageFunction(param, false);
    }

    @NotNull
    private JSONObject getFunctionSquarePageInfoOfBusinessType(FunctionSquareParam param, boolean isMy) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("data", new ArrayList<>());
        List<String> businessTypeList = new ArrayList<>();
        List<SysDictData> allBusinessType = getSquareAllBusinessType();
        if (CollectionUtils.isEmpty(allBusinessType)){
            log.warn("getSquareAllBusinessType is empty");
            return new JSONObject();
        }
        String businessTypeCode = param.getBusinessTypeCode();
        if (StringUtils.isNotBlank(businessTypeCode)) {
            businessTypeList.add(businessTypeCode);
        } else {
            businessTypeList.addAll(allBusinessType.stream().map(SysDictData::getDictValue).toList());
        }
        Long enterpriseId = param.getEnterpriseId();
        String name = param.getName();
        Integer pageSize = param.getPageSize();
        Integer pageNum = param.getPageNum();
        Boolean isFarm = param.getIsFarm();
        int total = squareDetailDao.selectSquarePageCountByBusinessType(isFarm, businessTypeList, pageNum, pageSize, name, isMy ? enterpriseId : null);
        if (total <= 0){
            return resultObj;
        }
        resultObj.put("total", total);
        Map<String, String> businessTypeMap = allBusinessType.stream().collect(Collectors.toMap(SysDictData::getDictValue, SysDictData::getDictLabel));
        List<FunctionDetailVo> functionDetailVos = squareDetailDao.selectSquarePageInfoByBusinessType(isFarm, businessTypeList, pageNum, pageSize, name, isMy ? enterpriseId : null);
        if (CollectionUtils.isEmpty(functionDetailVos)){
            return resultObj;
        }
        // 组装分类名称
        functionDetailVos.forEach(it -> it.setBusinessTypeName(businessTypeMap.getOrDefault(it.getBusinessTypeCode(), "")));
        // 功能需要购买 需要过滤出功能 然后查询购买情况
        functionDetailVos = handleActivationResult(enterpriseId, functionDetailVos);
        resultObj.put("data", functionDetailVos);
        return resultObj;
    }


    @NotNull
    private JSONObject getFunctionSquarePageInfoOfHomepageFunction(FunctionSquareParam param, boolean isMy) {
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("data", new ArrayList<>());
        List<String> typeList = new ArrayList<>();
        String businessTypeCode = param.getBusinessTypeCode();
        if (StringUtils.isNotBlank(businessTypeCode)) {
            typeList.add(businessTypeCode);
        }
        String name = param.getName();
        Integer pageSize = param.getPageSize();
        Integer pageNum = param.getPageNum();
        Boolean isFarm = param.getIsFarm();
        Long enterpriseId = param.getEnterpriseId();
        int total = squareDetailDao.selectSquarePageCountByHomepageFunction(isFarm, typeList, pageNum, pageSize, name, isMy ? enterpriseId : null);
        if (total <= 0){
            return resultObj;
        }
        resultObj.put("total", total);
        List<FunctionDetailVo> functionDetailVos = squareDetailDao.selectSquarePageInfoByHomepageFunction(isFarm, typeList, pageNum, pageSize, name, isMy ? enterpriseId : null);
        if (CollectionUtils.isEmpty(functionDetailVos)){
            return resultObj;
        }
        // 功能需要购买 需要过滤出功能 然后查询购买情况
        functionDetailVos = handleActivationResult(enterpriseId, functionDetailVos);
        resultObj.put("data", functionDetailVos);
        return resultObj;
    }

    @Override
    public JSONObject getFunctionSquareMyPageInfo(Integer tab, FunctionSquareParam param) {
        if (null == tab) {
            tab = BUSINESS_TYPE_TAB;
        }
        if (tab == BUSINESS_TYPE_TAB) {
            return getFunctionSquarePageInfoOfBusinessType(param, true);
        }
        return getFunctionSquarePageInfoOfHomepageFunction(param, true);
    }

    @Override
    public FunctionDetailVo getUserFunctionSquareDetail(Long functionId, Long enterpriseId, Integer type) {
        // 功能
        if (type == 1) {
            FunctionDetailVo functionDetailVo = functionDetailDao.selectVoDetail(functionId);
            if (null == functionDetailVo) {
                log.warn("getUserFunctionSquareDetail functionId:[{}] is not exist", functionId);
                return null;
            }
            FunctionPropertyParam functionPropertyParam = functionDetailVo.getFunctionPropertyParam();
            if (functionPropertyParam != null) {
                if (StringUtils.isNotBlank(functionPropertyParam.getFrequentQuestions())) {
                    functionPropertyParam.setFrequentQuestionList(new ArrayList<>(Arrays.asList(functionPropertyParam.getFrequentQuestions().split(";"))));
                } else {
                    functionPropertyParam.setFrequentQuestionList(new ArrayList<>());
                }
            }
            // 查询可以开通的数字人
            List<DigitalHuman> digitalHumanVos = digitalHumanDao.selectFunctionBindingHumanInfo(functionDetailVo.getCode());
            if (CollectionUtils.isEmpty(digitalHumanVos)) {
                log.warn("getUserFunctionSquareDetail functionId:[{}] digitalHumanVos is empty", functionId);
                return functionDetailVo;
            }
            functionDetailVo.setAvailableDigitalHumanList(digitalHumanVos);
            // 查询当前企业已经开通的数字人
            List<ActivationRecord> activationRecords = activationRecordDao.selectByEnterpriseIdAndFunctionId(enterpriseId, functionId);
            // 开通情况
            Boolean freeUse = functionDetailVo.getFreeUse();
            digitalHumanVos.forEach(it -> {
                        boolean anyMatch = activationRecords.stream().anyMatch(ar -> ar.getHumanId().equals(it.getId()));
                        it.setSelected(anyMatch || (freeUse != null && freeUse));
                    }
                    );
            functionDetailVo.setType(1);
            if (freeUse != null && freeUse) {
                functionDetailVo.setSelected(true);
            }
            return functionDetailVo;
        } else if (type == 2) {
            FunctionDetailVo vo = functionDetailDao.selectSkillDetail(functionId);
            if (null == vo) {
                log.warn("getUserFunctionSquareDetail type == 2, skillId:[{}] is not exist", functionId);
                return null;
            }
            List<String> frequentQuestionList = new ArrayList<>();
            SkillProperty skillProperty = skillPropertyDao.selectBySkillId(functionId);
            if (skillProperty != null) {
                if (StringUtils.isNotBlank(skillProperty.getFrequentQuestions())) {
                    frequentQuestionList.addAll(Arrays.asList(skillProperty.getFrequentQuestions().split(";")));
                }
            }
            if (CollectionUtils.isEmpty(frequentQuestionList) && StringUtils.isNotBlank(vo.getDescription())){
               frequentQuestionList.addAll(Arrays.asList(vo.getDescription().split(";")));
            }
            FunctionPropertyParam functionPropertyParam = new FunctionPropertyParam();
            functionPropertyParam.setFrequentQuestionList(frequentQuestionList);
            vo.setFunctionPropertyParam(functionPropertyParam);
            // 查询可以开通的数字人
            List<DigitalHuman> digitalHumanVos = digitalHumanDao.selectSkillBindingHumanInfo(vo.getId());
            if (CollectionUtils.isEmpty(digitalHumanVos)) {
                log.warn("getUserFunctionSquareDetail skillId:[{}] digitalHumanVos is empty", vo.getId());
                return vo;
            }
            vo.setAvailableDigitalHumanList(digitalHumanVos);
            vo.setType(2);
            return vo;
        } else {
            log.warn("getUserFunctionSquareDetail functionId:[{}] type:[{}] is not support", functionId, type);
            return null;
        }
    }


    @Override
    public JSONObject getDataPermissionPageInfo(FunctionSquareParam functionSquareParam) {
        // 查询所有的技能和功能
        JSONObject resultObj = new JSONObject();
        resultObj.put("total", 0);
        resultObj.put("list", new ArrayList<>());
        // 功能权限+技能权限+场景权限
        List<FunctionDetailVo> functionDetailVoList = Stream.concat(
                getChatbotPermission(functionSquareParam.getName(), functionSquareParam.getEnterpriseId()).stream(),
                getScenePermission(functionSquareParam.getBoId()).stream()
        ).toList();
        Integer pageNum = functionSquareParam.getPageNum();
        Integer pageSize = functionSquareParam.getPageSize();
        // 分页：第2页，每页10条
        List<FunctionDetailVo> pageData = CollUtil.sub(functionDetailVoList, pageNum, pageNum+ pageSize);
        resultObj.put("total", functionDetailVoList.size());
        resultObj.put("list", pageData);
        return resultObj;
    }

    /**
     * 获取功能和技能数据权限
     * @param name 功能名称
     * @param enterpriseId 企业id
     * @return 功能和技能数据权限
     */
    private List<FunctionDetailVo> getChatbotPermission(String name, Long enterpriseId) {
        List<SysDictData> allBusinessType = getSquareAllBusinessType();
        if (CollectionUtils.isEmpty(allBusinessType)) {
            log.warn("getSquareAllBusinessType is empty");
            return new ArrayList<>();
        }
        List<String> businessTypeList = allBusinessType.stream().map(SysDictData::getDictValue).toList();
        // 不传企业id默认个人身份 没有任何功能权限
        if (null == enterpriseId) {
            enterpriseId = 0L;
        }
        // 场级功能权限也展示
        boolean isFarm = false;
        return squareDetailDao.selectSquarePageInfoByBusinessType(isFarm, businessTypeList, 1, 10000, name, enterpriseId);
    }

    /**
     * 获取场景数据权限
     * @param boId
     * @return
     */
    private List<FunctionDetailVo> getScenePermission(Long boId) {
        return SceneUtils.getUserSceneList(boId);
    }
}
