package com.nxin.chatbot.digital.domain.param;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 回填 {@code function_property.skill_md_description} 入参。
 */
@Data
public class SkillMdDescriptionBackfillParam implements Serializable {

    /** 指定单条 function_detail.id；与 code 二选一，均空则批量 */
    private Long functionId;

    /** 指定单条 function_detail.code；与 functionId 二选一，均空则批量 */
    private String code;

    /** true=已有 skill_md_description 也重算 */
    private Boolean force;

    @Serial
    private static final long serialVersionUID = 1L;
}
