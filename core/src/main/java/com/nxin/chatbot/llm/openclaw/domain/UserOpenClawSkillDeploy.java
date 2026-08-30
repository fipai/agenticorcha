package com.nxin.chatbot.llm.openclaw.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * OpenClaw 用户标准技能下发记录。
 * <p>表：{@code user_openclaw_skill_deploy}；与 AI Ability {@code function_skill_sync_mapping} 分表。</p>
 */
@Data
public class UserOpenClawSkillDeploy implements Serializable {

    /** 主键 */
    private Long id;

    /** 系统 id，与 user_openclaw_binding 一致 */
    private Integer systemId;

    /** 用户 boId */
    private Long userId;

    /** function_detail.id */
    private Long functionId;

    /** function_detail.code */
    private String functionCode;

    /** english_name，对应 batch name / pod 技能目录名 */
    private String skillName;

    /** 上次成功 add/update 的 process_desc SHA-256（十六进制小写） */
    private String contentSha256;

    /** 对方 batch 返回的 deliveryId */
    private String lastDeliveryId;

    /** 下发状态：ready / deleted / failed，见 {@link com.nxin.chatbot.llm.openclaw.support.OpenClawSkillDeployConstants} */
    private String deployStatus;

    /** 最近一次 batch 动作：add / update / delete / skip */
    private String lastAction;

    /** 上次成功 add/update 时来源侧时间快照 max(detail.update_time, property.update_time) */
    private Date lastSourceUpdatedAt;

    /** 上次 batch 完成时间 */
    private Date lastSyncedAt;

    /** 失败原因摘要；成功时为空串 */
    private String lastErrorMessage;

    /** 创建时间 */
    private Date createTime;

    /** 更新时间 */
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 202606231001L;
}
