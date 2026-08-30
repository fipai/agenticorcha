package com.nxin.chatbot.digital.domain.arithmetic;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 脚本属性表
 * script_info
 */
@Data
public class ScriptInfo implements Serializable {
    private Long id;

    /**
     * 3:Python脚本 4:Sql脚本
     */
    private Integer type;

    /**
     * 脚本id
     */
    private String scriptId;

    /**
     * 数据集id
     */
    private Long dsId;

    /**
     * 脚本名称
     */
    private String name;

    /**
     * 脚本描述
     */
    private String description;

    /**
     * 依赖具体内容
     */
    private String dependency;

    /**
     * 脚本内容
     */
    private String content;

    /**
     * 说明文档id
     */
    private Long readmeId;

    /**
     * 执行类型 1:立即执行 2：定时执行
     */
    private Integer executionType;

    /**
     * 定时任务id
     */
    private String taskId;

    /**
     * 定时任务类型 1：海豚
     */
    private Integer taskType;

    /**
     * 任务明细
     */
    private String taskDetail;

    /**
     * 执行结果id
     */
    private String executionId;

    /**
     * 执行结果明细
     */
    private String executionResult;

    /**
     * 创建人
     */
    private Long createBy;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新人
     */
    private Long updateBy;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 状态 1:正常 0:删除
     */
    private Boolean status;

    private static final long serialVersionUID = 1L;
}