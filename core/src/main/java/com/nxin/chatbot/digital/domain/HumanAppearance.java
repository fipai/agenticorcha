package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 数字人外形设置
 * human_appearance
 */
@Data
public class HumanAppearance implements Serializable {
    /**
     * ID
     */
    private Long id;

    /**
     * 数字人ID
     */
    private Long humanId;

    /**
     * 问题字体颜色
     */
    private String questionFontsColor;

    /**
     * 问题背景颜色
     */
    private String questionBackgroundColor;

    /**
     * 回复字体颜色
     */
    private String replyFontsColor;

    /**
     * 回复背景颜色
     */
    private String replyBackgroundColor;

    /**
     * 主题色
     */
    private String theme;


    /**
     * 常用问题背景色
     */
    private String commonQuestionBackground;

    /**
     * 适配用的
     */
    private String common_question_background;
    private String common_question_border;
    /**
     * 常用问题边框颜色
     */
    private String commonQuestionBorder;
    /**
     * 3D形象类型 1:3D形象 2:视频文件 3:推流
     */
    private Integer imageType;

    /**
     * 客户端类型 1:web 2:app
     */
    private Integer clientType;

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
    private static final long serialVersionUID = 2303679208437227627L;
}