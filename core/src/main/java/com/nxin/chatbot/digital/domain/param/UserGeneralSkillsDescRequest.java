package com.nxin.chatbot.digital.domain.param;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 查询用户有权限的标准版技能描述（integration 入参）。
 */
@Data
public class UserGeneralSkillsDescRequest implements Serializable {

    private Long userId;

    private Long groupId;

    /** 会话 id，可选 */
    private String conversationId;

    /** 是否场级视角，未传按非场 */
    private Boolean isFarm;

    /** 企业 id；Apollo {@code ai.brain.use-enterprise-skill=true} 时必填 */
    private Long enterpriseId;

    /** 当前数字人 id；非空时并入 digital_function 绑定技能（同 human/info） */
    private Long humanId;

    @Serial
    private static final long serialVersionUID = 1L;
}
