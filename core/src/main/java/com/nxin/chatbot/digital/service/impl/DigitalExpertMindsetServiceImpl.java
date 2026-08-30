package com.nxin.chatbot.digital.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.RedisConstants;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.dao.*;
import com.nxin.chatbot.digital.domain.*;
import com.nxin.chatbot.digital.service.DigitalExpertMindsetService;
import com.nxin.chatbot.digital.vo.DigitalExpertMindsetVo;
import com.nxin.common.entity.SysResult;
import com.nxin.common.utils.OkHttpClientManager;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.*;

/**
 * 管理：
 *
 * @author wyy
 * @date 2024/04/28 15:15:40
 **/
@Service
@Slf4j
public class DigitalExpertMindsetServiceImpl implements DigitalExpertMindsetService {

    @Value("${langflow.domain:http://127.0.0.1}")
    private String langFlowHost;
    @Value("${release.setting:dev}")
    private String releaseSetting;

    private static final Logger logger = LoggerFactory.getLogger(DigitalExpertMindsetServiceImpl.class);
    @Resource
    private RedisCache redisCache;
    @Resource
    private DigitalExpertMindsetDao digitalExpertMindsetDao;
    @Resource
    private DigitalHumanDao digitalHumanDao;
    @Resource
    private ExpertMindsetDetailDao mindsetDetailDao;



    @Override
    public JSONObject getExpertMindsetMetaDataCacheListByHumanId(Long humanId) {
        //1 获取API元数据缓存数据
        JSONObject mindsetMetaObj = redisCache.getCacheObject(getExpertMindsetMetaDataCacheKey(humanId));
        if (null != mindsetMetaObj) {
            return mindsetMetaObj;
        }
        //2.1 获取专家分析列表
        List<DigitalExpertMindsetVo> mindsetVoList = getExpertMindsetCacheListByHumanId(humanId);
        if (!mindsetVoList.isEmpty()) {
            mindsetMetaObj = buildExpertMindsetSample(mindsetVoList);
            redisCache.setCacheObject(getExpertMindsetMetaDataCacheKey(humanId), mindsetMetaObj);
        }
        return mindsetMetaObj;
    }

    @Override
    public JSONArray getWorkflowDetailListByHumanId(Long humanId) {
        //2.1 获取专家分析列表
        JSONArray workflowData = new JSONArray();
        List<DigitalExpertMindsetVo> mindsetVoList = getExpertMindsetCacheListByHumanId(humanId);
        if (!mindsetVoList.isEmpty()) {
            workflowData = buildWorkflowDetailList(mindsetVoList);
        }
        return workflowData;
    }



    @Override
    public List<DigitalExpertMindsetVo> getExpertMindsetCacheListByHumanId(Long humanId) {
        List<DigitalExpertMindsetVo> expertMindsetVoList = redisCache.getCacheObject(getExpertMindSetListApiCacheKey(humanId));
        if (null == expertMindsetVoList) {
            expertMindsetVoList = getExpertMindsetListByHumanId(humanId);
        }
        return expertMindsetVoList;
    }


    @Override
    public List<DigitalExpertMindsetVo> getExpertMindsetListByHumanId(Long humanId) {
        List<DigitalExpertMindsetVo> mindsetVoList = digitalExpertMindsetDao.getExpertMindsetListByHumanId(humanId);
        if (mindsetVoList != null) {
            redisCache.setCacheObject(getExpertMindSetListApiCacheKey(humanId), mindsetVoList);
        }
        return mindsetVoList;
    }


    @Override
    public void deleteHumanExpertMindsetCache(Long humanId) {
        redisCache.deleteObject(getExpertMindSetListApiCacheKey(humanId));
        redisCache.deleteObject(getExpertMindsetMetaDataCacheKey(humanId));
        redisCache.deleteObject(getWorkflowDetailCacheKey(humanId));
        logger.info("【删除数字人export mindset-api缓存】humanId = {}", humanId);
    }


    @Override
    public SysResult<?> getHumanExpertMindsetInfo(Long humanId) {
        return SysResult.success(digitalExpertMindsetDao.getExpertMindsetListByHumanId(humanId));
    }

    @Override
    public SysResult<?> addHumanExpertMindset(DigitalExpertMindsetParam param) {
        Long humanId = param.getHumanId();
        DigitalHuman digitalHuman = digitalHumanDao.selectByPrimaryKey(humanId);
        if (null == digitalHuman) {
            logger.warn("数字人：【{}】不存在！", humanId);
            return SysResult.fail("数字人不存在！");
        }
        Long mindsetId = param.getMindsetId();
        ExpertMindsetDetail expertMindsetDetail = mindsetDetailDao.selectByPrimaryKey(mindsetId);
        if (null == expertMindsetDetail) {
            logger.warn("专家分析：【{}】不存在！", param.getId());
            return SysResult.fail("该专家分析不存在！");
        }
        DigitalExpertMindset digitalExpertMindset = digitalExpertMindsetDao.selectByHumanIdAndMindsetId(humanId, param.getMindsetId());
        if (null != digitalExpertMindset) {
            logger.warn("该专家分析：【{}】已绑定！", param);
            return SysResult.fail("该专家分析已绑定！");
        }
        DigitalExpertMindset insertParam = new DigitalExpertMindset();
        insertParam.setMindsetId(param.getMindsetId());
        insertParam.setHumanId(humanId);
        insertParam.setCreateBy(param.getCreateBy());
        insertParam.setUpdateBy(param.getUpdateBy());
        digitalExpertMindsetDao.insertSelective(insertParam);
        deleteHumanExpertMindsetCache(humanId);
        return SysResult.success("添加成功！");
    }

    @Override
    public SysResult<?> deleteHumanExpertMindset(DigitalExpertMindsetParam digitalExpertMindsetParam) {
        DigitalExpertMindset selectResult = digitalExpertMindsetDao.selectByHumanIdAndMindsetId(digitalExpertMindsetParam.getHumanId(), digitalExpertMindsetParam.getMindsetId());
        if (null == selectResult) {
            logger.warn("该专家分析不存在，digitalSkills：【{}】", digitalExpertMindsetParam);
            return SysResult.fail("该专家分析不存在！");
        }
        digitalExpertMindsetDao.deleteByPrimaryKey(selectResult.getId());
        deleteHumanExpertMindsetCache(selectResult.getHumanId());
        return SysResult.success("删除成功！");
    }


    private String getExpertMindSetListApiCacheKey(Long humanId) {
        return RedisConstants.EXPORT_MINDSET_LIST + humanId;
    }

    private String getExpertMindsetMetaDataCacheKey(Long humanId) {
        return RedisConstants.ExPORT_MINDSET_META + humanId;
    }


    private String getWorkflowDetailCacheKey(Long humanId) {
        return RedisConstants.WORKFLOW_DETAIL + humanId;
    }

    /**
     * 删除缓存
     */
    @Override
    public void deleteAllHumanExpertMindsetCache() {
        // 列表
        Collection<String> apiKeys = redisCache.keys(RedisConstants.EXPORT_MINDSET_LIST + "*");
        if (!CollectionUtils.isEmpty(apiKeys)) {
            for (String apiKey : apiKeys) {
                redisCache.deleteObject(apiKey);
            }
        }
        // 详细信息
        Collection<String> metaKeys = redisCache.keys(RedisConstants.ExPORT_MINDSET_META + "*");
        if (!CollectionUtils.isEmpty(metaKeys)) {
            for (String metaKey : metaKeys) {
                redisCache.deleteObject(metaKey);
            }
        }
    }
    @Override
    public void deleteHumanExpertMindsetCache(List<DigitalExpertMindset> mindsetList) {
        if (CollectionUtils.isEmpty(mindsetList)) {
            return;
        }
        mindsetList.forEach((item) -> {
            deleteHumanExpertMindsetCache(item.getHumanId());
        });
    }

    @Override
    public JSONObject getWorkflowDetail(String id) throws Exception {
        String url =  langFlowHost + "/api/v1/monitor/builds?flow_id="+id;
        String s = OkHttpClientManager.getRequest(url, null, 6000);
        JSONObject jsonObject = JSONObject.parseObject(s);
        JSONObject vertexBuilds = jsonObject.getJSONObject("vertex_builds");
        log.info("id：【{}】获取的结果是：【{}】", id, vertexBuilds);
        return vertexBuilds;
    }

    private JSONObject buildExpertMindsetSample(List<DigitalExpertMindsetVo> list) {
        if (CollectionUtils.isEmpty(list)) {
            return new JSONObject();
        }
        JSONObject resultObj = new JSONObject();
        for (DigitalExpertMindsetVo digitalExpertMindsetVo : list) {
            String questionCharacteristic = digitalExpertMindsetVo.getQuestionCharacteristic();
            String replyWay = digitalExpertMindsetVo.getReplyWay();
            if (StringUtils.isNotBlank(questionCharacteristic) && StringUtils.isNotBlank(replyWay)) {
                resultObj.put(questionCharacteristic, replyWay);
            }
        }
        return resultObj;
    }

    private JSONArray buildWorkflowDetailList(List<DigitalExpertMindsetVo> list) {
        if (CollectionUtils.isEmpty(list)) {
            return new JSONArray();
        }
        JSONArray resultData = new JSONArray();
        try {
            for (DigitalExpertMindsetVo digitalExpertMindsetVo : list) {
                String skillStreamUrl = digitalExpertMindsetVo.getSkillStreamUrl();
                if (StringUtils.isBlank(skillStreamUrl)){
                    continue;
                }
                int startIndex = skillStreamUrl.indexOf("flow/") + "flow/".length();
                int endIndex = skillStreamUrl.indexOf("/folder");
                 String id = skillStreamUrl.substring(startIndex, endIndex);
                JSONObject item = new JSONObject();
                // 工作流
                item.put("type", 2);
                item.put("name", digitalExpertMindsetVo.getMindsetName());
                item.put("summary", digitalExpertMindsetVo.getSummary());
                item.put("description", digitalExpertMindsetVo.getQuestionCharacteristic());
                // 输出参数和输入参数
                JSONObject parameters = new JSONObject();
                parameters.put("in_parameters", new JSONArray());
                parameters.put("out_parameters", new JSONArray());
                item.put("parameters", parameters);
                item.put("first_classify", new JSONArray());
                item.put("second_classify", new JSONArray());
                item.put("analyze_output_example", "");
                item.put("id", id);
                resultData.add(item);
            }
        } catch (RuntimeException e) {
            log.error("获取workflow data 失败：",e);
        }
        return resultData;
    }

    private JSONObject buildExpertMindset(List<DigitalExpertMindsetVo> list) {
        if (CollectionUtils.isEmpty(list)) {
            return new JSONObject();
        }
        JSONObject resultObj = new JSONObject();
        for (DigitalExpertMindsetVo digitalExpertMindsetVo : list) {
            String questionCharacteristic = digitalExpertMindsetVo.getQuestionCharacteristic();
            String replyWay = digitalExpertMindsetVo.getReplyWay();
            if (StringUtils.isNotBlank(questionCharacteristic)) {
                JSONObject value = new JSONObject();
                value.put("replyWay", replyWay);
                String skillStream = digitalExpertMindsetVo.getSkillStream();
                if (StringUtils.isBlank(skillStream)) {
                    skillStream = new JSONObject().toString();
                }
                value.put("workFlow", skillStream);
                resultObj.put(questionCharacteristic, value);
            }
        }
        return resultObj;
    }

}
