package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 回填 {@code skill_md_description} 统计结果。
 */
@Data
public class SkillMdDescriptionBackfillResultVo implements Serializable {

    private int total;

    private int success;

    private int skipped;

    private int failed;

    @Serial
    private static final long serialVersionUID = 1L;
}
