package com.nxin.chatbot.digital.vo;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 技能同步候选行（增量查询 / 归档查询共用载体）。
 */
@Data
public class SkillSyncCandidateVo implements Serializable {

    /**
     * 功能 id
     */
    private Long functionId;

    /**
     * 功能 code，对应 push.source_skill_id
     */
    private String code;

    /**
     * 技能名称，对应 push.name。
     */
    private String name;

    /**
     * 技能描述
     */
    private String description;

    /**
     * 图标地址
     */
    private String icon;

    /**
     * 归属类型：1 系统级 / 2 用户级
     */
    private Integer ownerType;

    /**
     * 归属主体 id：系统级为 0，用户级为 boId
     */
    private String ownerId;

    /**
     * 生命周期状态，对应 function_detail.state
     */
    private Integer state;

    /**
     * 主档更新时间，对应 push.source_updated_at
     */
    private Date updateTime;

    /**
     * 技能介绍
     */
    private String introduce;

    /**
     * 常见问题
     */
    private String frequentQuestions;

    /**
     * 标准流程 Markdown，写入 definition.process_desc
     */
    private String processDesc;

    /**
     * 标准版技能操作说明，写入 definition.instruction。
     */
    private String instruction;

    /**
     * 首个首页分类名称，对应 push.category
     */
    private String homepageCategoryName;

    /**
     * 权限中心功能 id（{@code function_external_binding} binding_type=2 的 external_id），对应 push.function_id
     */
    private String permissionCenterFunctionId;

    /**
     * 是否按归档推送（status=archived, publish=false）
     */
    private Boolean archive;

    /**
     * 是否按已删除推送（status=deleted, publish=false；权限中心绑定失效清理）
     */
    private Boolean deleted;

    @Serial
    private static final long serialVersionUID = 202606161002L;
}
