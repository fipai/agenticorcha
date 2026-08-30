package com.nxin.chatbot.llm.openclaw.vo;

import java.io.Serial;
import java.io.Serializable;
import lombok.Data;

/**
 * 全量 sync 上下文（CHAT_MESSAGE / POT_FIRST_READY 共用）。
 */
@Data
public class OpenClawSkillDeploySyncPayload implements Serializable {

    /** 系统 id */
    private Integer systemId;

    /** 用户 boId */
    private Long userId;

    /** 权限树 groupId */
    private Long groupId;

    /** 企业 id；企业功能树模式下与 general_skills 同源 */
    private Long enterpriseId;

    /** 会话 id，用于会话级 sync 间隔闸门 */
    private String conversationId;

    /** 是否场级功能，与 getPortalGeneralSkillsFunctionIds 同源 */
    private Boolean isFarm;

    /** 触发类型：CHAT_MESSAGE / POT_FIRST_READY */
    private String trigger;

    /** 当前数字人 id；非空时 deploy 合并绑人技能 */
    private Long humanId;

    @Serial
    private static final long serialVersionUID = 202608171001L;
}
