package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * function_detail + function_property 轻量联查行（general skills 描述解析用）。
 */
@Data
public class FunctionStandardSkillDescRowVo implements Serializable {

    private Long functionId;

    private String englishName;

    private Integer ownerType;

    private Integer versionType;

    private String skillMdDescription;

    @Serial
    private static final long serialVersionUID = 1L;
}
