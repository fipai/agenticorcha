package com.nxin.chatbot.digital.service;

import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.digital.domain.DigitalSkills;
import com.nxin.chatbot.digital.domain.MetabaseSkillsParam;
import com.nxin.common.entity.SysResult;

import java.util.List;

/**
 * 管理：数字人 skills
 */
public interface DigitalHumanSkillsService {


    JSONArray getSkillsApiMetaDataCacheListByHumanId(Long humanId);
    /**
     * 返回给大模型的技能明细（langflow 也放在里面了）
     * @param humanId
     * @return
     */
    JSONArray getHumanAllSkillMetaDataCache(Long humanId);

    List<DigitalSkills> getSkillsListByHumanId(Long humanId);

    void deleteSkillsApiCache(List<Long> humanIdList);


    /**
     * 新增或者更新数字人技能
     *
     * @param list list
     * @return int
     */
    int insertOrUpdateHumanSkills(long humanId, long boId, List<DigitalSkills> list);

    /**
     * 管理：分页查询所有metabase技能
     *
     * @return 列表
     */
    SysResult<?> getMetabaseSkillsPageList(MetabaseSkillsParam digitalSkills);

    /**
     * 管理：查询数字人已经选择的metabase api
     *
     * @param humanId humanId
     * @return SysResult
     */
    SysResult<?> getHumanSkillInfo(Long humanId, List<Integer> skillTypeList);


    /**
     * 管理：给数字人添加metabase 能力的
     *
     * @return 列表
     */
    SysResult<?> addHumanSkill(MetabaseSkillsParam digitalSkills);


    /**
     * 管理：删除数字人metabase 能力的
     *
     * @return 列表
     */
    SysResult<?> deleteHumanSkill(MetabaseSkillsParam digitalSkills);


    /**
     * 删除数字人skill list 和 meta 缓存
     */
    void deleteHumanSkillCache();

}
