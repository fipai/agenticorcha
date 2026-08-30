package com.nxin.chatbot.label.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * user_feedback 用户反馈
 * @author  文永远
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class UserFeedback extends PageInfo implements Serializable {
    private Long id;

    /**
     * 数字员工id
     */
    private Long humanId;

    /**
     * 数字员工名称
     */
    private String humanName;

    /**
     * 公众号id
     */
    private Long accountId;

    /**
     * 公众号名称
     */
    private String accountName;

    /**
     * 数据人角色类型：0-解答型, 1-分析型，2-规则型
     */
    private Integer roleType;

    /**
     * 数据人角色名称
     */
    private String roleTypeName;

    /**
     * 模型名称
     */
    private String modelName;

    /**
     * 问题id
     */
    private String questionId;

    /**
     * 问题内容
     */
    private String questionContent;

    /**
     * 回答id
     */
    private String answerId;

    /**
     * 回答内容
     */
    private String answerContent;

    /**
     * 分类id
     */
    private Long firstCategoryId;

    /**
     * 分类名称
     */
    private String firstCategoryName;

    /**
     * 类别id
     */
    private Long secondCategoryId;

    /**
     * 类别名称
     */
    private String secondCategoryName;

    /**
     * 标签id
     */
    private String labelId;

    /**
     * 标签名称
     */
    private String labelName;

    /**
     * 其他反馈
     */
    private String otherFeedback;

    /**
     * 创建人id
     */
    private Long createBy;

    /**
     * 创建人姓名
     */
    private String createName;

    private Date createTime;

    private Boolean status;

    @Serial
    private static final long serialVersionUID = 1691823866000L;
}