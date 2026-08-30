package com.nxin.chatbot.digital.service.function;

import com.nxin.chatbot.digital.domain.function.FunctionSkill;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import com.nxin.chatbot.digital.domain.function.FunctionSkillParam;
import com.nxin.chatbot.digital.vo.FunctionSkillsVo;
import com.nxin.common.entity.SysResult;

import java.util.List;

public interface FunctionSkillService {


    /**
     * 更新数字人function skill
     * @param functionSkillParam
     * @return
     */
    SysResult<?> updateFunctionSkill(FunctionSkillParam functionSkillParam, Long userId);


    /**
     * 更新数字人function skill 排序
     * @param list 列表
     * @return 影响行数
     */
    SysResult<?> updateFunctionSkillSort(List<FunctionSkill> list);

     /**
      * 添加数字人function skill
      * @param functionSkill
      * @return
      */
    SysResult<?> addFunctionSkill(FunctionSkill functionSkill);

     /**
      * 删除数字人function skill
      * @param functionSkill
      * @return
      */
    SysResult<?> deleteFunctionSkill(FunctionSkill functionSkill);

    /**
     * 获取数字人function skill 元数据
     * @param functionId 功能id
     * @param datasetToken 数据集token，用于数据集元信息；为空时与单条接口行为一致
     * @return 列表
     */
    FunctionSkillMetaInfo getFunctionSkillMetaInfo(Long functionId, String datasetToken);

    /**
     * 同 {@link #getFunctionSkillMetaInfo(Long, String)}；{@code loadDatasetViaApiSet=false} 时跳过 ApiSet，
     * 仅返回 skill_meta_list（旧版权限 legacy 场景）。
     */
    FunctionSkillMetaInfo getFunctionSkillMetaInfo(Long functionId, String datasetToken, boolean loadDatasetViaApiSet);

    /**
     * 门户 {@code general_skills_info} 专用：批量加载 meta 后过滤<strong>已发布</strong>，
     * 再按 {@code skill_english_name} 冲突消解（规则见
     * {@link com.nxin.chatbot.digital.support.GeneralSkillsMetaMergeRules}）。
     *
     * @param functionIds 前端 skillIds 顺序
     * @param token       数据集 token
     * @return 消解后列表，顺序与入参 skillIds 一致（非已发布及同名剔除项除外）
     */
    List<FunctionSkillMetaInfo> listPublishedGeneralSkillsMetaInfo(List<Long> functionIds, String token);

    /**
     * 同 {@link #listPublishedGeneralSkillsMetaInfo(List, String)}；
     * {@code loadDatasetViaApiSet=false} 时不经 ApiSet 填充 {@code dataset_meta_list}（legacy 权限）。
     */
    List<FunctionSkillMetaInfo> listPublishedGeneralSkillsMetaInfo(
        List<Long> functionIds, String token, boolean loadDatasetViaApiSet);

    /**
     * 获取功能绑定的技能雷彪
     * @param functionId
     * @param skillTypeList
     * @return
     */
    List<FunctionSkillsVo> getFunctionBoundSkillList(Long functionId, List<Integer> skillTypeList);

}

