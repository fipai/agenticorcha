package com.nxin.chatbot.llm.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import java.util.List;

import cn.afterturn.easypoi.excel.annotation.Excel;
import cn.afterturn.easypoi.excel.annotation.ExcelTarget;
import com.nxin.chatbot.label.domain.UserFeedback;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * chat_stage_list
 * @author 
 */
@Data
@Accessors(chain = true)
@ExcelTarget("chatStageList")
public class  ChatStageList implements Serializable {
    @Excel(name = "ID", orderNum = "0")
    private Long id;

    /**
     * 轮次id
     */
    private String messageRound;


    /**
     *会话Id
     */
    @Excel(name = "会话Id", orderNum = "2", width = 30)
    private String conversationId;

    /**
     * 问题id
     */
    private String questionId;

    /**
     * 数字人识别码
     */
    private String humanCode;

    /**
     *数字人名称
     */
    @Excel(name = "数字人名称", orderNum = "6", width = 15)
    private String humanName;

    /**
     * 人员id
     */
    @Excel(name = "用户boId", orderNum = "3")
    private Long boId;


    /**
     * 集团id
     */
    @Excel(name = "集团Id", orderNum = "5", width = 20)
    private Long groupId;

    /**
     * 企业id
     */
    private Long enterpriseId;

    /**
     * 场级id
     */
    private Long factoryId;

    /**
     * 用户姓名
     */
    @Excel(name = "用户姓名", orderNum = "4")
    private String userName;

    /**
     * 用户icon
     */
    private String userIcon;

    /**
     * 标题
     */
    @Excel(name = "问题", orderNum = "7", width = 40)
    private String title;

    /**
     * 问题数量
     */
    private Integer questionCount;

    /**
     * 开始时间戳
     */
    private Long startTimestamp;

    /**
     * 开始时间
     */
    @Excel(name = "创建时间", orderNum = "1", format = "yyyy-MM-dd HH:mm:ss",width = 20)
    private Date createTime;

    /**
     * 回复内容
     */
    @Excel(name = "回答", orderNum = "8", width = 100, height = 20)
    private String replyContent;

    /**
     * 更新时间
     */
    private Date updateTime;

    private Boolean status;

    /**
     * 回复内容
     */
    @Excel(name = "token数", orderNum = "9")
    private Integer tokenNum;

    /** 请求入口（sidecar 合并，非表字段） */
    private String replyTimingEntryPoint;

    /** 通道首包耗时 ms */
    private Integer firstWaitMs;

    /** 端到端总耗时 ms */
    private Integer replyTotalMs;

    /**
     * 回复内容
     */
    private List<UserFeedback> feedbackList;

    @Serial
    private static final long serialVersionUID = 1711003970L;
}