package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import com.nxin.common.entity.PageInfo;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.hibernate.validator.constraints.Length;


/**
 * command
 * @author slj
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class Command extends PageInfo implements Serializable {
    /**
     * ID
     */
    private Long id;

    /**
     * 归属企业ID，0=平台/未归属（企业端自维护）
     */
    private Long enterpriseId;

    /**
     * 归属集团ID，0=未归属（列名 group_org_id，避免与分类 group_id 冲突）
     */
    private Long groupOrgId;

    /**
     * 指令分类ID
     */
    @NotNull(message = "指令分类不能为空")
    private Long groupId;

    /**
     * 指令名
     */
    @NotBlank(message = "指令名不能为空")
    @Length(max = 20, message = "指令名称最多20字")
    private String name;

    /**
     * 概要描述 2000字以内
     */
    @NotBlank(message = "指令内容不能为空")
    @Length(max = 2000, message = "指令内容最多2000字")
    private String summary;

    /**
     * 图标地址
     */
//    @NotBlank(message = "指令图标不能为空")
    private String iconUrl;

    /**
     * 指令业务类型：1 常用指令，2 ai首页，3 报表，4 AI大脑
     */
    @NotNull(message = "类型不能为空")
    private Integer commandType;


    /**
     * 使用次数
     */
    private Long useNum;
    /**
     * 状态：0-删除,1-正常
     */
    private Boolean status;

    /**
     * 创建人ID
     */
    private Long createBy;

    /**
     * 创建人名称
     */
    private String createName;

    /**
     * 更新人ID
     */
    private Long updateBy;

    /**
     * 更新人名称
     */
    private String updateName;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1691982088000L;
}