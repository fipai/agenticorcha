package com.nxin.chatbot.digital.domain.function;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.annotation.JSONField;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 功能绑定的技能元信息
 * function_skill
 */
@Data
public class FunctionSkillMetaInfo implements Serializable {


    @JSONField(name = "skill_execute_type")
    private Integer skillExecuteType;

    /**
     * 与 {@code function_detail.resource_bind_type} 一致：1 仅工具 / 2 仅数据集 / 3 预留
     */
    @JSONField(name = "resource_bind_type")
    private Integer resourceBindType;

    @JSONField(name = "skill_meta_list")
    private JSONArray skillMetaList;


    /**
     * 功能id
     */
    private Long functionId;

    /**
     * 绑定的数据集元信息列表
     */
    @JSONField(name = "dataset_meta_list")
    private JSONArray datasetMetaList;

    /**
     * 功能提示语，取自 function_detail.prompt
     */
    @JSONField(name = "skill_prompt")
    private String skillPrompt;

    /**
     * 技能定义版本：1 兼容版 / 2 标准版；取自 function_detail.version_type
     */
    @JSONField(name = "version_type")
    private Integer versionType;

    /**
     * 技能英文名称；取自 function_detail.english_name
     */
    @JSONField(name = "name")
    private String skillEnglishName;

    /**
     * 技能中文名称；取自 function_detail.name
     */
    @JSONField(name = "name_cn")
    private String skillChineseName;

    /**
     * 数据归属类型：1-系统级 2-用户级 3-企业级；取自 function_detail.owner_type
     */
    @JSONField(name = "owner_type")
    private Integer ownerType;

    /**
     * 归属主体 ID：系统级为 0，用户级为 boId；取自 function_detail.owner_id
     */
    @JSONField(name = "owner_id")
    private String ownerId;

    /**
     * 生命周期状态；取自 function_detail.state。
     * 须可被 Redis（FastJSON2）序列化，供 {@code general_skills_info} 内存过滤。
     */
    private Integer state;

    @Serial
    private static final long serialVersionUID = 2867041596224447191L;
}
