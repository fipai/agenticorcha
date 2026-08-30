package com.nxin.chatbot.digital.domain;

import java.io.Serializable;
import java.util.Date;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * expert_mindset_detail
 *
 * @author
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class ExpertMindsetDetail extends PageInfo implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 名称
     */
    private String mindsetName;

    /**
     * 展示名称
     */
    private String summary;

    /**
     * 分类
     */
    private Long mindsetType;

    /**
     * 问题特征
     */
    private String questionCharacteristic;

    /**
     * 答复方式
     */
    private String replyWay;

    /**
     * 技能串流
     */
    private String skillStream;

    /**
     * 工作流地址
     */
    private String skillStreamUrl;

    /**
     * 创建人boId
     */
    private Long createrBoId;

    /**
     * 创建人姓名
     */
    private String createrUserName;

    /**
     * 更新人boId
     */
    private Long updateBoId;

    /**
     * 更新人姓名
     */
    private String updateUserName;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 状态
     */
    private Boolean status;

    private static final long serialVersionUID = 1L;
}