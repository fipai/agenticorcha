package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 技能同步第三方映射
 * function_skill_sync_mapping
 */
@Data
public class FunctionSkillSyncMapping implements Serializable {

    /**
     * 主键
     */
    private Long id;

    /**
     * 功能 id，对应 function_detail.id
     */
    private Long functionId;

    /**
     * 功能 code，对应接收方 source_skill_id
     */
    private String functionCode;

    /**
     * 来源系统标识，固定为 agenticorcha-console-service
     */
    private String sourceSystem;

    /**
     * 接收方 custom_skills 主键（push 响应 local_skill_id）
     */
    private String localSkillId;

    /**
     * 最近一次同步动作：created / updated / skipped / failed / archived
     */
    private String lastAction;

    /**
     * 上次推送使用的 source_updated_at（来源 function_detail.update_time）
     */
    private Date lastSourceUpdatedAt;

    /**
     * 上次同步完成时间
     */
    private Date lastSyncedAt;

    /**
     * 最近一次失败原因；成功时为空串
     */
    private String lastErrorMessage;

    /**
     * 上次推送的权限中心功能 id（binding_type=2 external_id）
     */
    private String lastPermissionCenterFunctionId;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 202606161001L;
}
