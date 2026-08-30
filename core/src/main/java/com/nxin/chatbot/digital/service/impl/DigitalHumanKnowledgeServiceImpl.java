package com.nxin.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.KnowledgeBaseUtils;
import com.nxin.chatbot.knowledge.support.EnterpriseKbScopeFilter;
import com.nxin.chatbot.knowledge.zsk.client.ZskKnowledgeApiClient;
import com.nxin.chatbot.knowledge.zsk.support.ZskMsgInputSupport;
import com.nxin.chatbot.digital.dao.DigitalHumanDao;
import com.nxin.chatbot.digital.dao.DigitalKnowledgeDao;
import com.nxin.chatbot.digital.dao.KnowledgeBaseDao;
import com.nxin.chatbot.digital.dao.KnowledgeBaseEnterpriseDao;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.DigitalKnowledge;
import com.nxin.chatbot.digital.domain.KnowledgeBase;
import com.nxin.chatbot.digital.domain.KnowledgeBaseDTO;
import com.nxin.chatbot.digital.enums.KnowledgeBaseFormType;
import com.nxin.chatbot.digital.param.ZskKnowledgeImportParam;
import com.nxin.chatbot.digital.service.DigitalHumanKnowledgeService;
import com.nxin.chatbot.digital.vo.KnowledgeBaseVo;
import com.nxin.chatbot.digital.vo.ZskKnowledgeCandidateVo;
import com.nxin.chatbot.digital.vo.ZskKnowledgeImportResultVo;
import com.nxin.common.entity.SysResult;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.multipart.MultipartFile;

import jakarta.annotation.Resource;

import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 管理：数字人 知识库
 *
 * @author
 * @date 2023/11/02 17:13:26
 **/
@Service
public class DigitalHumanKnowledgeServiceImpl implements DigitalHumanKnowledgeService {
    private static final Logger logger = LoggerFactory.getLogger(DigitalHumanKnowledgeServiceImpl.class);

    private static final int BASE_TYPE_ZSK = 3;
    private static final int BELONG_TYPE_NXIN = 0;
    private static final int KNOWLEDGE_TITLE_MAX_LEN = 40;


    @Resource
    private RedisCache redisCache;
    @Resource
    private KnowledgeBaseDao knowledgeBaseDao;
    @Resource
    private KnowledgeBaseEnterpriseDao knowledgeBaseEnterpriseDao;
    @Resource
    private ZskKnowledgeApiClient zskKnowledgeApiClient;
    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private DigitalKnowledgeDao digitalKnowledgeDao;
    @Resource
    private EnterpriseKbScopeFilter enterpriseKbScopeFilter;


    /**
     * 1.1 核心会话：knowledge-api列表查询
     *
     * @param humanId 数字人id
     * @return 列表
     */
    @Override
    public KnowledgeBaseDTO getKnowledgeCacheInfoByHumanId(Long humanId) {
        KnowledgeBaseDTO  knowledgeBaseDTO = redisCache.getCacheObject(getKnowledgeApiCacheKey(humanId));
        if (null == knowledgeBaseDTO) {
            knowledgeBaseDTO = getKnowledgeInfoByHumanId(humanId);
        }
        return knowledgeBaseDTO;
    }
    @Override
    public List<JSONObject> getKnowledgeCacheInfoByHumanIdV3(Long humanId) {
        String cacheKeyV3 = getKnowledgeApiCacheKeyV3(humanId);
        Object cacheObject = redisCache.getCacheObject(cacheKeyV3);
        if (cacheObject != null) {
           return JSONArray.parseArray(cacheObject.toString(), JSONObject.class);
        }
        List<KnowledgeBase> knowledgeBases = knowledgeBaseDao.selectHumanBaseList(humanId);
        if (CollectionUtils.isEmpty(knowledgeBases)) {
            return new ArrayList<>();
        }
        fillEnterpriseIds(knowledgeBases);
        List<JSONObject> resultList = new ArrayList<>();
        for (KnowledgeBase knowledgeBase : knowledgeBases) {
            JSONObject item = new JSONObject();
            String businessId = knowledgeBase.getBusinessId();
            if (null  == businessId){
                businessId = "";
            }
            item.put("id", businessId);
            item.put("name", knowledgeBase.getKnowledgeName());
            item.put("type", knowledgeBase.getBaseType());
            List<String> enterpriseIds = knowledgeBase.getEnterpriseIds();
            if (CollectionUtils.isEmpty(enterpriseIds)) {
                String enterpriseId = knowledgeBase.getEnterpriseId();
                enterpriseIds = List.of(StringUtils.isBlank(enterpriseId)
                        ? String.valueOf(EnterpriseKbScopeFilter.PLATFORM_ENTERPRISE_ID)
                        : enterpriseId.trim());
            }
            // 字符串写出，避免前端 Number 精度丢失
            item.put("enterpriseIds", enterpriseIds);
            item.put("enterpriseId", enterpriseIds.get(0));
            resultList.add(item);
        }
        redisCache.setCacheObject(cacheKeyV3, JSONArray.toJSONString(resultList), 24L, TimeUnit.HOURS);
        return resultList;
    }

    /**
     * 1.2 核心会话：数字人knowledge-api列表查询  同时缓存
     *
     * @param humanId 数字人id
     * @return 列表
     */
    @Override
    public KnowledgeBaseDTO getKnowledgeInfoByHumanId(Long humanId) {
        KnowledgeBaseDTO knowledgeBaseDTO = new KnowledgeBaseDTO();
        DigitalHuman digitalHuman = digitalHumanDao.selectByPrimaryKey(humanId);
        knowledgeBaseDTO.setKnowledgeType(digitalHuman.getKnowledgeType());
        List<KnowledgeBase> knowledgeBases = knowledgeBaseDao.selectHumanBaseList(humanId);
        if (CollectionUtils.isEmpty(knowledgeBases)) {
            knowledgeBaseDTO.setNameList(Collections.emptyList());
            knowledgeBaseDTO.setRagflowList(Collections.emptyList());
        } else {
            List<String> nameList = new ArrayList<>(knowledgeBases.size());
            List<JSONObject> ragflowList = new ArrayList<>(knowledgeBases.size());
            knowledgeBases.forEach(knowledgeBase -> {
                nameList.add(knowledgeBase.getKnowledgeName());
                JSONObject ragflowObj = new JSONObject();
                ragflowObj.put("name", knowledgeBase.getKnowledgeName());
                ragflowObj.put("id", knowledgeBase.getBusinessId());
                ragflowList.add(ragflowObj);
            });
            knowledgeBaseDTO.setNameList(nameList);
            knowledgeBaseDTO.setRagflowList(ragflowList);
        }
        redisCache.setCacheObject(getKnowledgeApiCacheKey(humanId), knowledgeBaseDTO);
        return knowledgeBaseDTO;
    }

    @Override
    public void deleteKnowledgeAllCache() {
        Collection<String> apiKeys = redisCache.keys(RedisConstants.KNOWLEDGE_API + "*");
        if (!CollectionUtils.isEmpty(apiKeys)) {
            for (String apiKey : apiKeys) {
                redisCache.deleteObject(apiKey);
            }
        }
        Collection<String> apiKeysV3 = redisCache.keys(RedisConstants.KNOWLEDGE_API_V3 + "*");
        if (!CollectionUtils.isEmpty(apiKeysV3)) {
            for (String apiKey : apiKeysV3) {
                redisCache.deleteObject(apiKey);
            }
        }
    }

    /**
     * 删除knowledge api 缓存
     *
     * @param humanId 数据人id
     * @return
     */
    @Override
    public void deleteKnowledgeApiCache(Long humanId) {
        redisCache.deleteObject(getKnowledgeApiCacheKey(humanId));
        redisCache.deleteObject(getKnowledgeApiCacheKeyV3(humanId));
        logger.info("【删除数字人knowledge-api缓存】humanId = {}", humanId);
    }


    @Override
    public SysResult<?> getKnowledgePageList(KnowledgeBase knowledgeBase) {
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("total", 1);
        jsonObject.put("list", Collections.emptyList());
        int amount = knowledgeBaseDao.selectTotalAmount(knowledgeBase);
        if (amount < 1) {
            return SysResult.success(jsonObject);
        }
        jsonObject.put("total", amount);
        List<KnowledgeBaseVo> pageList = knowledgeBaseDao.selectPageList(knowledgeBase);
        fillEnterpriseIds(pageList);
        jsonObject.put("list", pageList);
        return SysResult.success(jsonObject);
    }

    @Override
    public SysResult<?> getKnowledgeBaseInfo(long humanId) {
        JSONObject resulObj = new JSONObject();
        List<KnowledgeBase> list = knowledgeBaseDao.selectHumanBaseList(humanId);
        fillEnterpriseIds(list);
        resulObj.put("list", list);
        resulObj.put("type", digitalHumanDao.selectByPrimaryKey(humanId).getKnowledgeType());
        return SysResult.success(resulObj);
    }

    @Override
    public SysResult<?> addHumanKnowledge(DigitalKnowledge digitalKnowledge) {
        Long humanId = digitalKnowledge.getHumanId();
        DigitalHuman digitalHuman = digitalHumanDao.selectByPrimaryKey(humanId);
        if (null == digitalHuman) {
            logger.warn("数字人：【{}】不存在！", humanId);
            return SysResult.fail("数字人不存在！");
        }
        Long knowledgeId = digitalKnowledge.getKnowledgeId();
        KnowledgeBase selected = knowledgeBaseDao.selectByPrimaryKey(knowledgeId);
        if (null == selected){
            logger.warn("知识库：【{}】不存在！", knowledgeId);
            return SysResult.fail("知识库不存在！");
        }
        List<DigitalKnowledge> digitalKnowledges = digitalKnowledgeDao.selectHumanKnowledgeList(humanId, knowledgeId);
        if (!CollectionUtils.isEmpty(digitalKnowledges)) {
            logger.warn("该数字人：【{}】已经绑定该知识库：【{}】", humanId, knowledgeId);
            return SysResult.fail("该数字人已经绑定该知识库！");
        }
        digitalKnowledge.setBaseType(selected.getBaseType());
        digitalKnowledgeDao.insertSelective(digitalKnowledge);
        deleteKnowledgeApiCache(humanId);
        return SysResult.success("添加成功！");
    }

    @Override
    public SysResult<?> deleteHumanKnowledge(KnowledgeBase knowledgeBase, long humanId) {
        Long knowledgeId = knowledgeBase.getKnowledgeId();
        List<DigitalKnowledge> digitalKnowledges = digitalKnowledgeDao.selectHumanKnowledgeList(humanId, knowledgeId);
        if (CollectionUtils.isEmpty(digitalKnowledges)) {
            logger.warn("该数字人：【{}】没有绑定该知识库：【{}】", humanId, knowledgeBase.getKnowledgeId());
            return SysResult.fail("该数字人没有绑定该知识库！");
        }
        int i = digitalKnowledgeDao.deleteHumanKnowledge(humanId, knowledgeId);
        deleteKnowledgeApiCache(humanId);
        return SysResult.success("删除成功!");
    }

    @Override
    public SysResult<?> addKnowledgeBase(KnowledgeBase knowledgeBase) {
        String knowledgeName = knowledgeBase.getKnowledgeName();
        KnowledgeBase selectEntity = knowledgeBaseDao.selectByName(knowledgeName, true);
        if (selectEntity != null) {
            logger.warn("该名称的知识库已存在，name:【{}】", knowledgeName);
            return SysResult.fail("知识库名称重复！");
        }
        Integer baseType = knowledgeBase.getBaseType();
        if (baseType == 1) {
            Integer encodeTitleOnly = knowledgeBase.getEncodeTitleOnly();
            if (null == encodeTitleOnly) {
                logger.warn("数据库编码方式为空, knowledgeName:【{}】", knowledgeName);
                return SysResult.fail("数据库编码方式为空！");
            }
            // 同步大模型知识库
            JSONObject jsonObject = KnowledgeBaseUtils.createCollectionOfSelfCreated(knowledgeName);
            int code = jsonObject.getIntValue("code");
            if (KnowledgeBaseUtils.SUCCESS_CODE != code) {
                return SysResult.fail(jsonObject.getString("message"));
            }
        } else if (baseType == 2) {
            // 同步大模型知识库
            JSONObject jsonObject = KnowledgeBaseUtils.createCollectionOfRagflow(knowledgeName, knowledgeBase.getKnowledgeTitle());
            int code = jsonObject.getIntValue("code");
            if (code != 0) {
                return SysResult.fail(jsonObject.getString("message"));
            }
            JSONObject dataObj = jsonObject.getJSONObject("data");
            knowledgeBase.setBusinessId(dataObj.getString("id"));
        } else if (baseType == BASE_TYPE_ZSK) {
            // 手工登记 ZSK：businessId 为知识中台 UUID；knowledgeName 可独立维护
            if (StringUtils.isBlank(knowledgeName)) {
                return SysResult.fail("ZSK 知识库名称不能为空");
            }
            if (StringUtils.isBlank(knowledgeBase.getKnowledgeTitle())) {
                return SysResult.fail("ZSK 知识库标题不能为空");
            }
            String businessId = StringUtils.trimToNull(knowledgeBase.getBusinessId());
            if (businessId == null) {
                return SysResult.fail("ZSK 业务ID（businessId）不能为空");
            }
            if (businessId.length() > 64) {
                return SysResult.fail("业务ID最长64字符");
            }
            KnowledgeBase byBiz = knowledgeBaseDao.selectByBusinessId(businessId, BASE_TYPE_ZSK, true);
            if (byBiz != null) {
                return SysResult.fail("该 ZSK 业务ID已登记");
            }
            knowledgeBase.setBusinessId(businessId);
            knowledgeBase.setKnowledgeName(knowledgeName.trim());
            if (knowledgeBase.getEncodeTitleOnly() == null) {
                knowledgeBase.setEncodeTitleOnly(1);
            }
            if (knowledgeBase.getBelongType() == null) {
                knowledgeBase.setBelongType(BELONG_TYPE_NXIN);
            }
        } else {
            logger.warn("不支持的知识库类型，baseType:【{}】", baseType);
            return SysResult.fail("不支持的知识库类型");
        }
        if (knowledgeBase.getEnterpriseId() == null && CollectionUtils.isEmpty(knowledgeBase.getEnterpriseIds())) {
            knowledgeBase.setEnterpriseId(String.valueOf(EnterpriseKbScopeFilter.PLATFORM_ENTERPRISE_ID));
        }
        List<EnterpriseBinding> bindings = normalizeEnterpriseBindings(
                knowledgeBase.getEnterpriseIds(), knowledgeBase.getEnterpriseId(), knowledgeBase.getEnterpriseNames());
        knowledgeBaseDao.insertSelective(knowledgeBase);
        saveKnowledgeEnterprises(knowledgeBase.getKnowledgeId(), bindings);
        return SysResult.success("新增成功！");
    }

    @Override
    public SysResult<?> updateKnowledgeBase(KnowledgeBase knowledgeBase) {
        if (knowledgeBase == null || knowledgeBase.getKnowledgeId() == null) {
            return SysResult.fail("知识库ID不能为空");
        }
        KnowledgeBase existing = knowledgeBaseDao.selectByPrimaryKey(knowledgeBase.getKnowledgeId());
        if (existing == null || !Boolean.TRUE.equals(existing.getStatus())) {
            return SysResult.fail("知识库不存在");
        }
        KnowledgeBase updateKnowledgeBase = new KnowledgeBase();
        updateKnowledgeBase.setKnowledgeId(knowledgeBase.getKnowledgeId());
        if (StringUtils.isNotBlank(knowledgeBase.getKnowledgeTitle())) {
            updateKnowledgeBase.setKnowledgeTitle(knowledgeBase.getKnowledgeTitle());
        }
        if (StringUtils.isNotBlank(knowledgeBase.getKnowledgeName())) {
            String newName = knowledgeBase.getKnowledgeName().trim();
            KnowledgeBase byName = knowledgeBaseDao.selectByName(newName, true);
            if (byName != null && !byName.getKnowledgeId().equals(existing.getKnowledgeId())) {
                return SysResult.fail("知识库名称重复！");
            }
            updateKnowledgeBase.setKnowledgeName(newName);
        }
        // 业务ID独立维护（含清空：显式传空串时写空）
        if (knowledgeBase.getBusinessId() != null) {
            String businessId = StringUtils.trimToEmpty(knowledgeBase.getBusinessId());
            if (businessId.length() > 64) {
                return SysResult.fail("业务ID最长64字符");
            }
            if (BASE_TYPE_ZSK == existing.getBaseType() && StringUtils.isBlank(businessId)) {
                return SysResult.fail("ZSK 业务ID不能为空");
            }
            if (StringUtils.isNotBlank(businessId)) {
                Integer checkType = existing.getBaseType() == null ? BASE_TYPE_ZSK : existing.getBaseType();
                KnowledgeBase byBiz = knowledgeBaseDao.selectByBusinessId(businessId, checkType, true);
                if (byBiz != null && !byBiz.getKnowledgeId().equals(existing.getKnowledgeId())) {
                    return SysResult.fail("该业务ID已被其他知识库使用");
                }
            }
            updateKnowledgeBase.setBusinessId(businessId);
        }
        updateKnowledgeBase.setUpdateBy(knowledgeBase.getUpdateBy());
        updateKnowledgeBase.setUpdateName(knowledgeBase.getUpdateName());
        updateKnowledgeBase.setUpdateTime(new Date());
        // 归属范围：传了 enterpriseIds（含仅平台 [0]）或 enterpriseId 即覆盖写入（平台与企业互斥）
        boolean touchEnterprise = knowledgeBase.getEnterpriseIds() != null
                || knowledgeBase.getEnterpriseId() != null;
        if (touchEnterprise) {
            List<EnterpriseBinding> bindings = normalizeEnterpriseBindings(
                    knowledgeBase.getEnterpriseIds(), knowledgeBase.getEnterpriseId(), knowledgeBase.getEnterpriseNames());
            saveKnowledgeEnterprises(knowledgeBase.getKnowledgeId(), bindings);
            List<Long> humanIds = digitalKnowledgeDao.selectHumanIdList(knowledgeBase.getKnowledgeId());
            if (!CollectionUtils.isEmpty(humanIds)) {
                for (Long humanId : humanIds) {
                    deleteKnowledgeApiCache(humanId);
                }
            }
        }
        knowledgeBaseDao.updateByPrimaryKeySelective(updateKnowledgeBase);
        return SysResult.success("编辑成功！");
    }

    @Override
    public SysResult<?> deleteKnowledgeBase(Long boId, KnowledgeBase knowledgeBase) {
        Long knowledgeId = knowledgeBase.getKnowledgeId();
        String s = digitalKnowledgeDao.selectHumanNameStr(knowledgeId);
        if (StringUtils.isNotBlank(s)) {
            logger.warn("该知识库：【{}】已绑定数字人：【{}】不能删除", knowledgeId, s);
            return SysResult.fail(String.format("当前知识库已绑定数字人：%S，解绑后删除！", s));
        }
        KnowledgeBase selectResult = knowledgeBaseDao.selectByPrimaryKey(knowledgeId);
        if (null == selectResult){
            logger.warn("没有找到该知识库，id:【{}】", knowledgeId);
            return SysResult.fail("没有找到该知识库!");
        }
        Long createBy = selectResult.getCreateBy();
        if (!createBy.equals(boId)){
            logger.warn("非创建人不能删除，createBy：【{}】, boId:【{}】",createBy, boId);
            return SysResult.fail("非创建人不能删除！");
        }
        Integer baseType = selectResult.getBaseType();
        JSONObject jsonObject;
        if (baseType == 1) {
            jsonObject = KnowledgeBaseUtils.deleteCollection(selectResult.getKnowledgeName());
            int code = jsonObject.getIntValue("code");
            if (KnowledgeBaseUtils.SUCCESS_CODE != code) {
                return SysResult.fail(jsonObject.getString("message"));
            }
        } else if (baseType == 2) {
            jsonObject = KnowledgeBaseUtils.deleteCollectionOfRagflow(selectResult.getBusinessId());
            int code = jsonObject.getIntValue("code");
            // 102 知识库不存在
            if (code != 0 && code != 102) {
                return SysResult.fail(jsonObject.getString("message"));
            }
        } else if (baseType == BASE_TYPE_ZSK) {
            // ZSK 仅删除本地登记，不调知识中台
        } else {
            return SysResult.fail("不支持的数据库类型！");
        }
        knowledgeBaseDao.deleteByPrimaryKey(knowledgeId);
        digitalKnowledgeDao.deleteByKnowledgeId(knowledgeId);
        return SysResult.success("删除成功！");
    }

    @Override
    public SysResult<?> importKnowledge(String collectionName, MultipartFile file) {
        KnowledgeBase selectEntity = knowledgeBaseDao.selectByName(collectionName, true);
        if (null == selectEntity) {
            logger.warn("该名称的知识库不存在，name:【{}】", collectionName);
            return SysResult.fail("该知识库不存在！");
        }
        String fileName = file.getOriginalFilename();
        Integer baseType = selectEntity.getBaseType();
        JSONObject resultObj;
        Integer formType = getFormType(fileName);
        if (baseType  == 1){
            if (null == formType){
                logger.warn("不支持的文件类型：【{}】, collectionName:【{}】", fileName, collectionName);
                return SysResult.fail("不支持该类型文件！");
            }
            Integer encodeTitleOnly = selectEntity.getEncodeTitleOnly();
            if (null == encodeTitleOnly){
                logger.warn("数据库编码方式为空，collectionName:【{}】", collectionName);
                return SysResult.fail("数据库编码方式为空！");
            }
            resultObj = KnowledgeBaseUtils.importKnowledge(collectionName, file, encodeTitleOnly);
            int code = resultObj.getIntValue("code");
            if (KnowledgeBaseUtils.SUCCESS_CODE != code) {
                return SysResult.fail(resultObj.getString("message"));
            }
        }else if ( baseType  == 2){
            resultObj = KnowledgeBaseUtils.importKnowledgeOfRagflow(selectEntity.getBusinessId(), file);
            int code = resultObj.getIntValue("code");
            if (code != 0) {
                return SysResult.fail(resultObj.getString("message"));
            }
            JSONArray jsonArray = resultObj.getJSONArray("data");
            if (!CollectionUtils.isEmpty(jsonArray)){
                for (Object o : jsonArray) {
                    JSONObject jsonObject = JSONObject.parseObject(o.toString());
                    String documentId = jsonObject.getString("id");
                    JSONObject analysisResult = KnowledgeBaseUtils.analysisDocumentOfRagflow(documentId, selectEntity.getBusinessId());
                    logger.info("解析文件：【{}】返回结果：【{}】", documentId, analysisResult);
                    int code1 = analysisResult.getIntValue("code");
                    if (code1 != 0){
                        return SysResult.fail("解析文件异常");
                    }
                }
            }
        } else if (baseType == BASE_TYPE_ZSK) {
            return SysResult.fail("ZSK 知识库请在知识中台维护文档");
        }else {
            return SysResult.fail("不支持的数据库类型");
        }
        logger.info("collectionName:【{}】获取的formType:【{}】", collectionName, formType);
        if (formType != null){
            KnowledgeBase knowledgeBase = new KnowledgeBase();
            knowledgeBase.setKnowledgeId(selectEntity.getKnowledgeId());
            knowledgeBase.setFormType(formType);
            knowledgeBaseDao.updateByPrimaryKeySelective(knowledgeBase);
        }
        return SysResult.success("导入成功！");
    }

    @Override
    public SysResult<?> listZskCandidates(String cookie, Boolean includeShared) {
        boolean include = includeShared == null || includeShared;
        JSONObject zskResponse = zskKnowledgeApiClient.listUserKnowledgeBases(cookie, include);
        if (!zskResponse.getBooleanValue("success")) {
            return SysResult.fail(zskResponse.getString("message"));
        }
        JSONArray data = zskResponse.getJSONArray("data");
        List<String> businessIds = new ArrayList<>();
        if (!CollectionUtils.isEmpty(data)) {
            for (int i = 0; i < data.size(); i++) {
                JSONObject item = data.getJSONObject(i);
                if (item != null && StringUtils.isNotBlank(item.getString("id"))) {
                    businessIds.add(item.getString("id"));
                }
            }
        }
        Map<String, KnowledgeBase> importedMap = new HashMap<>();
        if (!CollectionUtils.isEmpty(businessIds)) {
            List<KnowledgeBase> importedList = knowledgeBaseDao.selectByBusinessIds(businessIds, BASE_TYPE_ZSK, true);
            if (!CollectionUtils.isEmpty(importedList)) {
                for (KnowledgeBase knowledgeBase : importedList) {
                    importedMap.put(knowledgeBase.getBusinessId(), knowledgeBase);
                }
            }
        }
        List<ZskKnowledgeCandidateVo> candidates = new ArrayList<>();
        if (!CollectionUtils.isEmpty(data)) {
            for (int i = 0; i < data.size(); i++) {
                JSONObject item = data.getJSONObject(i);
                if (item == null) {
                    continue;
                }
                ZskKnowledgeCandidateVo vo = new ZskKnowledgeCandidateVo();
                String businessId = item.getString("id");
                vo.setBusinessId(businessId);
                vo.setName(item.getString("name"));
                vo.setType(item.getString("type"));
                vo.setVisibility(item.getString("visibility"));
                vo.setKnowledgeCount(item.getInteger("knowledge_count"));
                vo.setChunkCount(item.getInteger("chunk_count"));
                vo.setIsOwner(item.getBoolean("is_owner"));
                vo.setMemberRole(item.getString("member_role"));
                KnowledgeBase imported = importedMap.get(businessId);
                vo.setAlreadyImported(imported != null);
                vo.setLocalKnowledgeId(imported == null ? null : imported.getKnowledgeId());
                candidates.add(vo);
            }
        }
        return SysResult.success(candidates);
    }

    @Override
    public SysResult<?> listZskImportedIds() {
        List<String> ids = knowledgeBaseDao.selectZskImportedBusinessIds(BASE_TYPE_ZSK, true);
        if (CollectionUtils.isEmpty(ids)) {
            return SysResult.success(Collections.emptyList());
        }
        return SysResult.success(ids);
    }

    @Override
    public SysResult<?> importZskKnowledgeBases(ZskKnowledgeImportParam param, Long createBy, String createName) {
        if (param == null || CollectionUtils.isEmpty(param.getItems())) {
            return SysResult.fail("导入列表不能为空");
        }
        ZskKnowledgeImportResultVo resultVo = new ZskKnowledgeImportResultVo();
        Set<String> processedIds = new HashSet<>();
        List<EnterpriseBinding> bindings = normalizeEnterpriseBindings(
                param.getEnterpriseIds(), param.getEnterpriseId(), param.getEnterpriseNames());
        for (ZskKnowledgeImportParam.Item item : param.getItems()) {
            if (item == null) {
                continue;
            }
            String businessId = StringUtils.trimToNull(item.getBusinessId());
            if (businessId == null) {
                resultVo.getFailures().add(new ZskKnowledgeImportResultVo.Failure(null, "ID为空"));
                continue;
            }
            if (!processedIds.add(businessId)) {
                resultVo.setSkipCount(resultVo.getSkipCount() + 1);
                continue;
            }
            KnowledgeBase existing = knowledgeBaseDao.selectByBusinessId(businessId, BASE_TYPE_ZSK, true);
            if (existing == null) {
                KnowledgeBase byName = knowledgeBaseDao.selectByName(businessId, true);
                if (byName != null && BASE_TYPE_ZSK == byName.getBaseType()) {
                    existing = byName;
                }
            }
            if (existing != null) {
                resultVo.setSkipCount(resultVo.getSkipCount() + 1);
                continue;
            }
            String title = StringUtils.trimToEmpty(item.getName());
            if (title.length() > KNOWLEDGE_TITLE_MAX_LEN) {
                resultVo.getFailures().add(new ZskKnowledgeImportResultVo.Failure(businessId, "标题超过40字符"));
                continue;
            }
            if (StringUtils.isBlank(title)) {
                resultVo.getFailures().add(new ZskKnowledgeImportResultVo.Failure(businessId, "名称为空"));
                continue;
            }
            KnowledgeBase knowledgeBase = new KnowledgeBase();
            knowledgeBase.setKnowledgeName(businessId);
            knowledgeBase.setKnowledgeTitle(title);
            knowledgeBase.setBusinessId(businessId);
            knowledgeBase.setBaseType(BASE_TYPE_ZSK);
            knowledgeBase.setBelongType(BELONG_TYPE_NXIN);
            knowledgeBase.setEncodeTitleOnly(1);
            knowledgeBase.setStatus(true);
            knowledgeBase.setCreateBy(createBy);
            knowledgeBase.setUpdateBy(createBy);
            knowledgeBase.setCreateName(createName);
            knowledgeBase.setUpdateName(createName);
            knowledgeBaseDao.insertSelective(knowledgeBase);
            saveKnowledgeEnterprises(knowledgeBase.getKnowledgeId(), bindings);
            resultVo.setSuccessCount(resultVo.getSuccessCount() + 1);
        }
        return SysResult.success(resultVo);
    }

    @Override
    public JSONObject mergeBoundZskIntoMsgInput(Long humanId, JSONObject msgInput) {
        if (humanId == null) {
            return msgInput;
        }
        List<KnowledgeBase> boundList = knowledgeBaseDao.selectHumanBaseList(humanId);
        return ZskMsgInputSupport.mergeBoundZskKnowledgeBaseIds(boundList, msgInput);
    }

    @Override
    public JSONObject mergeBoundZskIntoMsgInput(DigitalHuman digitalHuman, Long sessionEnterpriseId, JSONObject msgInput) {
        Long humanId = digitalHuman == null ? null : digitalHuman.getId();
        JSONObject merged = mergeBoundZskIntoMsgInput(humanId, msgInput);
        Long effective = enterpriseKbScopeFilter.resolveEffectiveEnterpriseId(digitalHuman, sessionEnterpriseId);
        return enterpriseKbScopeFilter.filterMsgInputKnowledgeBaseIds(merged, effective);
    }

    @Override
    public String mergeBoundZskIntoMsgInputString(Long humanId, String msgInput) {
        JSONObject parsed = null;
        if (StringUtils.isNotBlank(msgInput)) {
            try {
                parsed = JSONObject.parseObject(msgInput);
            } catch (RuntimeException e) {
                logger.warn("mergeBoundZskIntoMsgInputString parse error, humanId={}", humanId, e);
            }
        }
        JSONObject merged = mergeBoundZskIntoMsgInput(humanId, parsed);
        if (merged == null) {
            return msgInput;
        }
        return merged.toJSONString();
    }

    @Override
    public String mergeBoundZskIntoMsgInputString(DigitalHuman digitalHuman, Long sessionEnterpriseId, String msgInput) {
        JSONObject parsed = null;
        if (StringUtils.isNotBlank(msgInput)) {
            try {
                parsed = JSONObject.parseObject(msgInput);
            } catch (RuntimeException e) {
                logger.warn("mergeBoundZskIntoMsgInputString parse error, humanId={}",
                        digitalHuman == null ? null : digitalHuman.getId(), e);
            }
        }
        JSONObject merged = mergeBoundZskIntoMsgInput(digitalHuman, sessionEnterpriseId, parsed);
        if (merged == null) {
            return msgInput;
        }
        return merged.toJSONString();
    }

    @Override
    public List<JSONObject> getKnowledgeCacheInfoByHumanIdV3(DigitalHuman digitalHuman, Long sessionEnterpriseId) {
        if (digitalHuman == null || digitalHuman.getId() == null) {
            return new ArrayList<>();
        }
        List<JSONObject> all = getKnowledgeCacheInfoByHumanIdV3(digitalHuman.getId());
        Long effective = enterpriseKbScopeFilter.resolveEffectiveEnterpriseId(digitalHuman, sessionEnterpriseId);
        return enterpriseKbScopeFilter.filterV3CacheItems(all, effective);
    }

    private Integer getFormType(String fileName) {
        if (StringUtils.isBlank(fileName)){
            return null;
        }
        String extension = fileName.substring(fileName.lastIndexOf(".") + 1);
        return  KnowledgeBaseFormType.selectTypeByName(extension);
    }

    private void fillEnterpriseIds(List<? extends KnowledgeBase> list) {
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        List<Long> knowledgeIds = new ArrayList<>();
        for (KnowledgeBase kb : list) {
            if (kb != null && kb.getKnowledgeId() != null) {
                knowledgeIds.add(kb.getKnowledgeId());
            }
        }
        if (knowledgeIds.isEmpty()) {
            return;
        }
        List<com.nxin.chatbot.digital.domain.KnowledgeBaseEnterprise> rows =
                knowledgeBaseEnterpriseDao.selectByKnowledgeIds(knowledgeIds);
        Map<Long, List<Long>> idMap = new HashMap<>();
        Map<Long, List<String>> nameMap = new HashMap<>();
        if (!CollectionUtils.isEmpty(rows)) {
            for (com.nxin.chatbot.digital.domain.KnowledgeBaseEnterprise row : rows) {
                if (row == null || row.getKnowledgeId() == null) {
                    continue;
                }
                long ent = row.getEnterpriseId() == null
                        ? EnterpriseKbScopeFilter.PLATFORM_ENTERPRISE_ID
                        : row.getEnterpriseId();
                idMap.computeIfAbsent(row.getKnowledgeId(), k -> new ArrayList<>()).add(ent);
                String name = StringUtils.defaultString(row.getEnterpriseName());
                if (ent == EnterpriseKbScopeFilter.PLATFORM_ENTERPRISE_ID && StringUtils.isBlank(name)) {
                    name = "平台共享";
                }
                nameMap.computeIfAbsent(row.getKnowledgeId(), k -> new ArrayList<>()).add(name);
            }
        }
        for (KnowledgeBase kb : list) {
            if (kb == null || kb.getKnowledgeId() == null) {
                continue;
            }
            List<Long> ents = idMap.get(kb.getKnowledgeId());
            if (CollectionUtils.isEmpty(ents)) {
                ents = List.of(EnterpriseKbScopeFilter.PLATFORM_ENTERPRISE_ID);
            }
            List<String> asStrings = ents.stream().map(String::valueOf).toList();
            kb.setEnterpriseIds(asStrings);
            List<String> names = nameMap.get(kb.getKnowledgeId());
            if (CollectionUtils.isEmpty(names)) {
                names = asStrings.stream()
                        .map(id -> "0".equals(id) ? "平台共享" : "")
                        .toList();
            }
            kb.setEnterpriseNames(names);
            String firstNonPlatform = asStrings.stream()
                    .filter(id -> id != null && !"0".equals(id))
                    .findFirst()
                    .orElse(asStrings.get(0));
            kb.setEnterpriseId(firstNonPlatform);
        }
    }

    private void saveKnowledgeEnterprises(Long knowledgeId, List<EnterpriseBinding> bindings) {
        if (knowledgeId == null || CollectionUtils.isEmpty(bindings)) {
            return;
        }
        knowledgeBaseEnterpriseDao.deleteByKnowledgeId(knowledgeId);
        for (EnterpriseBinding binding : bindings) {
            if (binding == null || binding.enterpriseId() == null) {
                continue;
            }
            String name = StringUtils.trimToEmpty(binding.enterpriseName());
            if (binding.enterpriseId() == EnterpriseKbScopeFilter.PLATFORM_ENTERPRISE_ID && StringUtils.isBlank(name)) {
                name = "平台共享";
            }
            if (name.length() > 200) {
                name = name.substring(0, 200);
            }
            knowledgeBaseEnterpriseDao.insertIgnore(knowledgeId, binding.enterpriseId(), name);
        }
    }

    private record EnterpriseBinding(Long enterpriseId, String enterpriseName) {
    }

    /**
     * 平台与企业互斥；保留 id 与 name 同序对齐。
     */
    private List<EnterpriseBinding> normalizeEnterpriseBindings(List<String> enterpriseIds,
                                                                String singleEnterpriseId,
                                                                List<String> enterpriseNames) {
        LinkedHashMap<Long, String> ordered = new LinkedHashMap<>();
        if (!CollectionUtils.isEmpty(enterpriseIds)) {
            for (int i = 0; i < enterpriseIds.size(); i++) {
                Long id = parseEnterpriseIdStrict(enterpriseIds.get(i));
                if (id == null) {
                    continue;
                }
                String name = "";
                if (!CollectionUtils.isEmpty(enterpriseNames) && i < enterpriseNames.size()) {
                    name = StringUtils.trimToEmpty(enterpriseNames.get(i));
                }
                ordered.putIfAbsent(id, name);
            }
        }
        if (ordered.isEmpty()) {
            Long single = parseEnterpriseIdStrict(singleEnterpriseId);
            if (single != null) {
                ordered.put(single, "");
            }
        }
        if (ordered.isEmpty() || ordered.containsKey(EnterpriseKbScopeFilter.PLATFORM_ENTERPRISE_ID)) {
            return List.of(new EnterpriseBinding(EnterpriseKbScopeFilter.PLATFORM_ENTERPRISE_ID, "平台共享"));
        }
        List<EnterpriseBinding> result = new ArrayList<>(ordered.size());
        ordered.forEach((id, name) -> result.add(new EnterpriseBinding(id, name)));
        return result;
    }

    /**
     * 平台与企业互斥：含 0（或仅平台）时只保留 [0]；否则只保留 &gt;0 的企业 ID。
     * 入参用字符串解析为 Long，避免前端 JSON number 精度问题（须传字符串）。
     */
    private List<Long> normalizeEnterpriseIds(List<String> enterpriseIds, String singleEnterpriseId) {
        return normalizeEnterpriseBindings(enterpriseIds, singleEnterpriseId, null).stream()
                .map(EnterpriseBinding::enterpriseId)
                .toList();
    }

    private Long parseEnterpriseIdStrict(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        String trimmed = raw.trim();
        if (!trimmed.matches("\\d{1,19}")) {
            logger.warn("非法企业ID（须为数字字符串）: {}", raw);
            return null;
        }
        try {
            return Long.parseLong(trimmed);
        } catch (NumberFormatException e) {
            logger.warn("企业ID超出 Long 范围: {}", raw);
            return null;
        }
    }

    private String getKnowledgeApiCacheKey(Long humanId) {
        return RedisConstants.KNOWLEDGE_API + humanId;
    }

    private String getKnowledgeApiCacheKeyV3(Long humanId) {
        return RedisConstants.KNOWLEDGE_API_V3 + humanId;
    }


}
