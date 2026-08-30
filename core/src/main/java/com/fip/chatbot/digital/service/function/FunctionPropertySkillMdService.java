package com.nxin.chatbot.digital.service.function;

import com.nxin.chatbot.digital.domain.param.SkillMdDescriptionBackfillParam;
import com.nxin.common.entity.SysResult;

/**
 * {@code function_property.skill_md_description} 解析与回填。
 */
public interface FunctionPropertySkillMdService {

    /**
     * 标准版技能在 process_desc 变更后，尝试解析并写入 skill_md_description。
     */
    void syncFromProcessDescIfStandard(Long functionId, Integer versionType, String processDesc, String code);

    /**
     * 从已有 process_desc 回填 skill_md_description（上线后处理老数据）。
     */
    SysResult<?> backfillSkillMdDescription(SkillMdDescriptionBackfillParam param);
}
