package com.nxin.chatbot.label.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * label_category
 * @author 
 */
@Data
public class LabelCategory implements Serializable {
    /**
     * ID-分类/类别 一级分类 二级类别
     */
    private Long categoryId;

    /**
     * 父ID-分类id
     */
    private Long parentId;

    /**
     * 系统id：默认-聊天机器人chatbot-01
     */
    private String systemId;

    /**
     * 分类/类别
     */
    private String name;

    /**
     * 状态：0-删除,1-正常
     */
    private Boolean status;

    /**
     * 创建人ID
     */
    private Long createBy;

    /**
     * 更新人ID
     */
    private Long updateBy;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1691733986000L;
}