package com.nxin.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.chatbot.digital.dao.DigitalSkillsDao;
import com.nxin.chatbot.digital.dao.SkillDetailDao;
import com.nxin.chatbot.digital.domain.DigitalSkills;
import com.nxin.chatbot.digital.domain.MetabaseSkillsParam;
import com.nxin.chatbot.digital.domain.SkillDetail;
import com.nxin.chatbot.digital.enums.SkillsCategoryType;
import com.nxin.chatbot.digital.service.DigitalHumanSkillsService;
import com.nxin.chatbot.digital.service.MetabaseCategoryService;
import com.nxin.chatbot.digital.service.MetabaseSkillService;
import com.nxin.chatbot.digital.service.SkillDetailService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @Description: 元数据技能服务实现类
 * @Author: wenyongyuan
 * @Date: 2025/12/8
 **/
@Service
@Slf4j
public class MetabaseSkillServiceImpl implements MetabaseSkillService {
    @Resource
    private MetabaseCategoryService<MetabaseSkillsParam> metabaseCategoryService;
    @Resource
    private SkillDetailService skillDetailService;
    @Resource
    private SkillDetailDao skillDetailDao;
    @Resource
    private DigitalSkillsDao digitalSkillsDao;
    @Resource
    private DigitalHumanSkillsService digitalHumanSkillsService;


    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteMetabaseSkillsApiAllCache() throws ParseException {
        //  查询所有metabase 大数据接口
        MetabaseSkillsParam param = new MetabaseSkillsParam();
        param.setMetabasePageIndex(1);
        param.setMetabasePageSize(10000);
        JSONObject jsonObject = metabaseCategoryService.selectPageList(param);
        JSONArray list = jsonObject.getJSONArray("list");
        if (CollectionUtils.isEmpty(list)) {
            log.warn("从metabase查询大模型接口数量为空， MetabaseSkillsParam ：{}", param);
            return;
        }
        HashMap<Long, SkillDetail> newMetaBaseIdDetailMap = convertToSkillDetail(list);
        // skill detail
        updateSkillDetail(newMetaBaseIdDetailMap);
        // digital skill
        handleDigitalSkill(newMetaBaseIdDetailMap);
        // redis cache
        digitalHumanSkillsService.deleteHumanSkillCache();
    }

    /**
     * metabase to  DigitalSkills
     * 返回的key 为 metabaseId
     *
     * @param data
     * @return
     */
    private HashMap<Long, SkillDetail> convertToSkillDetail(JSONArray data) throws ParseException {
        HashMap<Long, SkillDetail> resultMap = new HashMap<>();
        if (CollectionUtils.isEmpty(data)) {
            log.warn("大数据查询的大模型接口为空！");
            return new HashMap<>();
        }
        for (Object datum : data) {
            SkillDetail item = new SkillDetail();
            JSONObject jsonObject = JSONObject.parseObject(datum.toString());
            item.setType(SkillsCategoryType.METABASE.getId());
            Long metaBaseID = jsonObject.getLong("MetaBaseID");
            String metaBaseIdStr = String.valueOf(metaBaseID);
            item.setStrategyId(metaBaseIdStr);
            item.setStrategyContent(jsonObject.getString("Guid"));
            item.setCreateBy(Long.valueOf(jsonObject.getString("bo_id_opr")));
            item.setUpdateBy(Long.valueOf(jsonObject.getString("bo_id_opr")));
            String dCreate = jsonObject.getString("dCreate");
            if (StringUtils.isNotBlank(dCreate)) {
                SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'+00:00'");
                Date parse = format.parse(dCreate);
                item.setCreateTime(parse);
            }
            String dUpdate = jsonObject.getString("dUpdate");
            if (StringUtils.isNotBlank(dUpdate)) {
                SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'+00:00'");
                Date parse = format.parse(dUpdate);
                item.setCreateTime(parse);
            }
            resultMap.put(metaBaseID, item);
        }
        StringBuilder idStr = new StringBuilder();
        for (Long metaBaseId : resultMap.keySet()) {
            idStr.append(metaBaseId).append(",");
        }
        String substring = idStr.substring(0, idStr.length() - 1);
        JSONArray jsonArray = metabaseCategoryService.selectMetadata(substring);
        log.info("返回的元数据是：【{}】", jsonArray);
        for (Object o : jsonArray) {
            JSONObject jsonObject = JSONObject.parseObject(o.toString());
            packageParametersFromMeta(resultMap, jsonObject);
        }
        return resultMap;

    }

    /**
     * 从元数据组装参数
     * <p>
     * <p>
     * * {
     * * 	"url": "http://dsjapi.i.nxin.com/api/metaBase/68E65772-D6D6-4DEB-A9C1-D08A8656FCFE/data",
     * * 	"name": "get_anomaly_alert",
     * * 	"domain": "猪联网",
     * * 	"method": "post",
     * * 	"url_test": "http://dsjapi.t.nxin.com/api/metaBase/68E65772-D6D6-4DEB-A9C1-D08A8656FCFE/data",
     * * 	"parameters": {
     * * 		"in_parameters": {
     * * 			"type": "11",
     * * 			"others": [{
     * * 				"name": "groupId",
     * * 				"type": "text",
     * * 				"DEFAULT": "0",
     * * 				"bHeader": "0",
     * * 				"lm_name": "",
     * * 				"display_name": "集团ID",
     * * 				"parameter_id": "2341b934-40e6-90ed-6038-6bd671466cf3",
     * * 				"lm_description": ""
     * *                        }]* 		},
     * * 		"out_parameters": [{
     * * 			"mold": 1,
     * * 			"name": "pigfarm_productprompt_count",
     * * 			"sort": 7,
     * * 			"type": 2,
     * * 			"lm_name": "",
     * * 			"display_name": "猪场生产提示数量(头)",
     * * 			"lm_description": ""
     * * 		}]
     * * 	},
     * * 	"description": "获取场内生产异常提示"
     * * }
     *
     * @param resultMap
     * @param jsonObject
     */
    private void packageParametersFromMeta(HashMap<Long, SkillDetail> resultMap, JSONObject jsonObject) {
        Long metaBaseID = jsonObject.getLong("MetaBaseID");
        SkillDetail skillDetail = resultMap.get(metaBaseID);
        if (null == skillDetail) {
            return;
        }
        String json = jsonObject.getString("json");
        if (StringUtils.isBlank(json)) {
            return;
        }
        JSONObject jsonObj = JSONObject.parseObject(json);
        skillDetail.setDomain(jsonObj.getString("domain"));
        skillDetail.setUrl(jsonObj.getString("url"));
        skillDetail.setUrlTest(jsonObj.getString("url_test"));
        String method = jsonObj.getString("method");
        if ("post".equals(method.toLowerCase(Locale.ROOT))) {
            skillDetail.setMethod(1);
        } else if ("get".equals(method.toLowerCase(Locale.ROOT))) {
            skillDetail.setMethod(2);
        } else {
            log.warn("该方法：{}不支持,metabaseId:{}", method, metaBaseID);
        }
        skillDetail.setContentType(ConstantConfig.CONTENT_TYPE_FORM);
        JSONObject parameters = jsonObj.getJSONObject("parameters");
        String in_parameters = parameters.getString("in_parameters");
        // 处理枚举值信息
        if (in_parameters != null) {
            skillDetail.setInParameters(in_parameters);
            JSONArray jsonArray = JSONArray.parseArray(in_parameters);
            if (CollectionUtils.isEmpty(jsonArray)) {
                skillDetail.setInParametersAnalysis(in_parameters);
            } else {
                List<JSONObject> inParametersAnalysisList = new ArrayList<>();
                for (Object o : jsonArray) {
                    JSONObject itemObj = JSONObject.parseObject(o.toString());
                    String name = itemObj.getString("name");
                    JSONObject inParametersAnalysis = skillDetailService.handleInParametersEnumData(itemObj, name);
                    inParametersAnalysisList.add(inParametersAnalysis);
                }
                if (!CollectionUtils.isEmpty(inParametersAnalysisList)) {
                    skillDetail.setInParametersAnalysis(JSONObject.toJSONString(inParametersAnalysisList));
                } else {
                    skillDetail.setInParametersAnalysis(JSONArray.toJSONString(new ArrayList<>()));
                }
            }
        } else {
            skillDetail.setInParameters(new JSONArray().toString());
            skillDetail.setInParametersAnalysis(new JSONArray().toString());
        }
        String out_parameters = parameters.getString("out_parameters");
        if (out_parameters != null) {
            skillDetail.setOutParameters(out_parameters);
        }
        skillDetail.setName(jsonObj.getString("name"));
        skillDetail.setDescription(jsonObj.getString("description"));
        skillDetail.setAnalyzeOutputExample(jsonObj.getString("analyze_output_example"));
    }


    /**
     * 处理skill detail
     *
     * @param newMetaBaseIdDetailMap
     */
    private void updateSkillDetail(HashMap<Long, SkillDetail> newMetaBaseIdDetailMap) {
        // 查询之前的metabase类型的数据
        List<SkillDetail> oldMetabaseSkillList = skillDetailDao.selectMetabaseSkillDetail();
        Map<String, SkillDetail> oldMetabaseMap = oldMetabaseSkillList.stream().collect(Collectors.toMap(SkillDetail::getStrategyId, Function.identity(), (oldValue, newValue) -> oldValue));
        // 需要删除的(旧的有新的没有的)
//        for (String s : oldMetabaseMap.keySet()) {
//            if (!newMetaBaseIdDetailMap.containsKey(Long.valueOf(s))) {
//                skillDetailDao.deleteByStrategyId(s);
//            }
//        }
        // 需要添加的(旧的没有新的有的)
        for (Long l : newMetaBaseIdDetailMap.keySet()) {
            if (!oldMetabaseMap.containsKey(l.toString())) {
                //
                SkillDetail toInsert = newMetaBaseIdDetailMap.get(l);
                skillDetailService.applyAutoGeneratedCode(toInsert);
                skillDetailDao.insertSelective(toInsert);
            }
        }
        // 需要更新的
        if (!CollectionUtils.isEmpty(oldMetabaseSkillList)) {
            for (SkillDetail detail : oldMetabaseSkillList) {
                String strategyId = detail.getStrategyId();
                if (StringUtils.isBlank(strategyId)) {
                    log.warn("metabase skill 策略id为空，跳过更新，detail：{}", detail);
                    continue;
                }
                SkillDetail mapValue = newMetaBaseIdDetailMap.get(Long.valueOf(strategyId));
                if (null == mapValue) {
                    log.warn("metabase skill 策略id在新的map中不存在，跳过更新，detail：{}", detail);
                    continue;
                }
                SkillDetail updateDetail = new SkillDetail();
                BeanUtils.copyProperties(mapValue, updateDetail);
                updateDetail.setId(detail.getId());
                updateDetail.setUpdateBy(detail.getUpdateBy());
                // 运营端手动配置的 required 需保留：按参数 name 从旧记录合并到新同步的入参 JSON
                mergeInParametersRequiredFromOld(detail, updateDetail);
                skillDetailDao.updateByPrimaryKeySelective(updateDetail);
            }
        }
    }

    /**
     * 将旧 skill 入参 JSON 数组中已显式存在的 required（按 name）合并到新入参上，避免 Metabase 同步覆盖运营端配置。
     */
    private void mergeInParametersRequiredFromOld(SkillDetail oldDetail, SkillDetail newDetail) {
        newDetail.setInParametersAnalysis(
            mergeRequiredFromOldParametersJson(oldDetail.getInParametersAnalysis(), newDetail.getInParametersAnalysis()));
        newDetail.setInParameters(
            mergeRequiredFromOldParametersJson(oldDetail.getInParameters(), newDetail.getInParameters()));
    }

    /**
     * 仅当旧 JSON 中某参数项包含 required 键时，按 name 覆盖到新 JSON 对应项上。
     *
     * @return 合并后的字符串；无需变更或解析失败时返回原 newJson
     */
    private String mergeRequiredFromOldParametersJson(String oldJson, String newJson) {
        if (StringUtils.isBlank(newJson)) {
            return newJson;
        }
        if (StringUtils.isBlank(oldJson)) {
            return newJson;
        }
        JSONArray oldArr;
        JSONArray newArr;
        try {
            oldArr = JSONArray.parseArray(oldJson);
            newArr = JSONArray.parseArray(newJson);
        } catch (RuntimeException e) {
            log.warn("mergeRequired: 解析入参 JSON 失败, e={}", e.getMessage());
            return newJson;
        }
        if (oldArr == null || newArr == null || oldArr.isEmpty()) {
            return newJson;
        }
        Map<String, Object> requiredByName = new HashMap<>();
        for (int i = 0; i < oldArr.size(); i++) {
            JSONObject o = oldArr.getJSONObject(i);
            if (o == null || !o.containsKey("required")) {
                continue;
            }
            String name = o.getString("name");
            if (StringUtils.isBlank(name)) {
                continue;
            }
            requiredByName.put(name, o.get("required"));
        }
        if (requiredByName.isEmpty()) {
            return newJson;
        }
        boolean changed = false;
        for (int i = 0; i < newArr.size(); i++) {
            JSONObject n = newArr.getJSONObject(i);
            if (n == null) {
                continue;
            }
            String name = n.getString("name");
            if (StringUtils.isBlank(name) || !requiredByName.containsKey(name)) {
                continue;
            }
            Boolean b = toRequiredBoolean(requiredByName.get(name));
            if (b != null) {
                n.put("required", b);
                changed = true;
            }
        }
        return changed ? JSONArray.toJSONString(newArr) : newJson;
    }

    private static Boolean toRequiredBoolean(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Boolean) {
            return (Boolean) v;
        }
        if (v instanceof Number) {
            return ((Number) v).intValue() != 0;
        }
        if (v instanceof String) {
            String s = ((String) v).trim();
            if ("0".equals(s) || "false".equalsIgnoreCase(s)) {
                return false;
            }
            return true;
        }
        return null;
    }

    /**
     * 处理 digital skill
     *
     * @param newMetaBaseIdDetailMap
     */
    private void handleDigitalSkill(HashMap<Long, SkillDetail> newMetaBaseIdDetailMap) {
        // 查询之前已经存在的 digital metabase  skill
        List<DigitalSkills> oldHumanSkillList = digitalSkillsDao.selectMetabaseSkill();
        // 之前没有直接返回
        if (CollectionUtils.isEmpty(oldHumanSkillList)) {
            return;
        }
        List<DigitalSkills> updateDigitalSkillList = new ArrayList<>();
        // 现在一个都没有则删除所有之前绑定关系
        if (CollectionUtils.isEmpty(newMetaBaseIdDetailMap)) {
            List<Long> delIdList = oldHumanSkillList.stream().map(DigitalSkills::getId).collect(Collectors.toList());
            digitalSkillsDao.deleteByIdList(delIdList);
        } else {
            HashSet<Long> delIdList = new HashSet<>();
            // 旧的中有但是新的中没有 则表示该skill 被删除了要删除绑定关系(删除根据strategyId 更新根据id)
            for (DigitalSkills digitalSkills : oldHumanSkillList) {
                String strategyId = digitalSkills.getStrategyId();
                SkillDetail skillDetail = newMetaBaseIdDetailMap.get(Long.valueOf(strategyId));
                // 删除了的
                if (null == skillDetail) {
                    delIdList.add(digitalSkills.getId());
                } else {
                    updateDigitalSkillList.add(digitalSkills);
                }
            }
            List<SkillDetail> skillDetails = skillDetailDao.selectMetabaseSkillDetail();
            Map<String, SkillDetail> detailStrategyMap = skillDetails.stream().collect(Collectors.toMap(SkillDetail::getStrategyId, Function.identity(), (oldValue, newValue) -> oldValue));
            // 需要删除
            if (!CollectionUtils.isEmpty(delIdList)) {
                digitalSkillsDao.deleteByIdList(new ArrayList<>(delIdList));
            }
            // 需要更新
            if (!CollectionUtils.isEmpty(updateDigitalSkillList)) {
                for (DigitalSkills digitalSkills : updateDigitalSkillList) {
                    String strategyId = digitalSkills.getStrategyId();
                    SkillDetail skillDetail = detailStrategyMap.get(strategyId);
                    if (null == skillDetail) {
                        log.warn("metabase skill 策略id在新的map中不存在，跳过更新，detail：{}", digitalSkills);
                        continue;
                    }
                    DigitalSkills updateDigitalSkills = new DigitalSkills();
                    updateDigitalSkills.setId(digitalSkills.getId());
                    updateDigitalSkills.setStrategyContent(skillDetail.getStrategyContent());
                    updateDigitalSkills.setName(skillDetail.getName());
                    updateDigitalSkills.setDescription(skillDetail.getDescription());
                    digitalSkillsDao.updateByPrimaryKeySelective(digitalSkills);
                }
            }
        }
    }


}
