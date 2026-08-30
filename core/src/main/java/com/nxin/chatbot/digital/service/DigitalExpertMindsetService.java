package com.nxin.chatbot.digital.service;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.digital.domain.DigitalExpertMindset;
import com.nxin.chatbot.digital.domain.DigitalExpertMindsetParam;
import com.nxin.chatbot.digital.vo.DigitalExpertMindsetVo;
import com.nxin.common.entity.SysResult;

import java.util.List;

/**
 * 管理：数字人 export mindset
 */
public interface DigitalExpertMindsetService {

    /**
     * 1.0 核心会话：export mindset-api 元数据列表查询  同时缓存
     *
     * @param humanId 数字人id
     * @return 列表
     */
    JSONObject getExpertMindsetMetaDataCacheListByHumanId(Long humanId);


    /**
     * 获取工作流详情
     * @param humanId
     * @return
     */
    JSONArray getWorkflowDetailListByHumanId(Long humanId);


    /**
     * 1.1 核心会话：export mindset-api列表查询
     *
     * @param humanId 数字人id
     * @return 列表
     */
    List<DigitalExpertMindsetVo> getExpertMindsetCacheListByHumanId(Long humanId);

    /**
     * 1.2 核心会话：export mindset-api列表查询  同时缓存
     *
     * @param humanId 数字人id
     * @return 列表
     */
    List<DigitalExpertMindsetVo> getExpertMindsetListByHumanId(Long humanId);

    /**
     * 删除export mindset api 缓存
     *
     * @param humanId 数据人id
     * @return
     */
    void deleteHumanExpertMindsetCache(Long humanId);

    /**
     * 管理：查询数字人已经选择的metabase api
     *
     * @param humanId
     * @return
     */
    SysResult<?> getHumanExpertMindsetInfo(Long humanId);


    /**
     * 管理：给数字人添加metabase 能力的
     *
     * @return 列表
     */
    SysResult<?> addHumanExpertMindset(DigitalExpertMindsetParam digitalExpertMindsetParam);


    /**
     * 管理：删除数字人metabase 能力的
     *
     * @return 列表
     */
    SysResult<?> deleteHumanExpertMindset(DigitalExpertMindsetParam digitalExpertMindsetParam);


    /**
     * 删除数字人expertMindset list 和 meta 缓存
     */
    void deleteAllHumanExpertMindsetCache();


    /**
     * 批量删除human expert mindset cache
     * @param
     */
    void deleteHumanExpertMindsetCache(List<DigitalExpertMindset> mindsetList);


    /**
     * 获取工作流详情
     * @param id
     * @return
     * @throws Exception
     */
    JSONObject getWorkflowDetail(String id) throws Exception;


}
