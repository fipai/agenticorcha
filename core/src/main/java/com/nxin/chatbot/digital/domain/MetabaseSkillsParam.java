package com.nxin.chatbot.digital.domain;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: metabase skills 请求参数
 * @Author: wenyongyuan
 * @Date: 2023/10/11
 **/
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class MetabaseSkillsParam extends DigitalSkills implements Serializable {


    /**
     * limit pageNum,pageSize
     * 分页起始位置
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private Integer metabasePageIndex = 1;
    /**
     * 数量
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private Integer metabasePageSize = 10;


    @Serial
    private static final long serialVersionUID = 1697010538000L;
}
