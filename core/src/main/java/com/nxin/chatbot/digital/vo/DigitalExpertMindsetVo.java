package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.DigitalExpertMindset;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * digital_skills
 * 数字人技能
 *
 * @author
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class DigitalExpertMindsetVo extends DigitalExpertMindset implements Serializable {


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
     * 状态
     */
    private Boolean status;

    /**
     * 分析类型
     */
    private String mindsetTypeName;

    /**
     * 工作流地址
     */
    private String skillStreamUrl;

    @Serial
    private static final long serialVersionUID = 1696989328000L;
}