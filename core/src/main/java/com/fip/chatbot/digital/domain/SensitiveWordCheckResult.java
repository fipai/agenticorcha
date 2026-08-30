package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 敏感词识别结果记录表
 * sensitive_word_check_result
 */
@Data
public class SensitiveWordCheckResult implements Serializable {
    /**
     * ID
     */
    private Long id;

    /**
     * 问题ID
     */
    private String questionId;

    /**
     * 会话ID
     */
    private String conversationId;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 企业ID
     */
    private Long enterpriseId;

    /**
     * 数字人编码
     */
    private String digitalHumanCode;

    /**
     * 问题内容
     */
    private String questionContent;

     /**
     * 请求URL
     */
    private String reqUrl;

    /**
     * 识别结果：1-通过，2-疑似，3-拒绝
     */
    private Integer checkResult;

    /**
     * 校验对象：1-问题（文字），2-回复，3-图片
     */
    private Integer contentCheckType;

    /**
     * 命中来源：0-未命中，1-本地规则，2-第三方敏感词，3-图片审核
     */
    private Integer hitSource;

    /**
     * 匹配到的敏感词（JSON数组）
     */
    private String matchedWords;

    /**
     * 匹配到的敏感词数量
     */
    private Integer matchedCount;

    /**
     * 用户IP地址
     */
    private String ipAddress;

    /**
     * 创建时间
     */
    private Date createTime;

    @Serial
    private static final long serialVersionUID = 4272241280143085570L;
}