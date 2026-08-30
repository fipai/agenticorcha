package com.nxin.chatbot.dophin.domain;

import lombok.Data;

import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * @Description: 流程定义
 * @Author: wenyongyuan
 * @Date: 2025/7/22
 **/
@Data
public class ProcessDefinition {
    /**
     * 流程ID
     */
    private Long id;

    /**
     * 流程代码
     */
    private Long code;

    /**
     * 流程名称
     */
    private String name;

    /**
     * 版本号
     */
    private Integer version;

    /**
     * 发布状态
     */
    private String releaseState;

    /**
     * 所属项目代码
     */
    private Long projectCode;

    /**
     * 流程描述
     */
    private String description;

    /**
     * 全局参数(JSON字符串)
     */
    private String globalParams;

    /**
     * 全局参数列表
     */
    private List<Object> globalParamList;

    /**
     * 全局参数映射
     */
    private Map<String, Object> globalParamMap;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 启用标志(YES/NO)
     */
    private String flag;

    /**
     * 创建用户ID
     */
    private Integer userId;

    /**
     * 创建用户名
     */
    private String userName;

    /**
     * 项目名称
     */
    private String projectName;

    /**
     * 任务位置信息(JSON字符串)
     */
    private String locations;

    /**
     * 调度发布状态
     */
    private String scheduleReleaseState;

    /**
     * 超时时间(秒)
     */
    private Integer timeout;

    /**
     * 修改人
     */
    private String modifyBy;

    /**
     * 告警组ID
     */
    private Long warningGroupId;

    /**
     * 执行类型(PARALLEL/SERIAL)
     */
    private String executionType;
}
