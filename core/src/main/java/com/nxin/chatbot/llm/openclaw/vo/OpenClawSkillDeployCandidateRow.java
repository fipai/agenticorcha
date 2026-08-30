package com.nxin.chatbot.llm.openclaw.vo;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 可下发 OpenClaw 标准技能查询行（期望集合单条）。
 */
@Data
public class OpenClawSkillDeployCandidateRow implements Serializable {

    /** function_detail.id */
    private Long functionId;

    /** function_detail.code */
    private String functionCode;

    /** function_detail.english_name，映射 batch name */
    private String englishName;

    /** function_detail.owner_type，用于同名 english_name 消解 */
    private Integer ownerType;

    /** function_detail.version_type，查询已滤 version_type=2 */
    private Integer versionType;

    /** function_detail.state，查询已滤 state=1 */
    private Integer state;

    /** function_detail.update_time */
    private Date detailUpdateTime;

    /** function_property.process_desc（base64 tar 原文） */
    private String processDesc;

    /** function_property.update_time */
    private Date propertyUpdateTime;

    @Serial
    private static final long serialVersionUID = 202606231002L;
}
