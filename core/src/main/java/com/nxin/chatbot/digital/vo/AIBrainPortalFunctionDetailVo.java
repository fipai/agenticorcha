package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 门户 AI 大脑「按 id 查详情」精简响应（仅含技能商店详情页常用字段）。
 */
@Data
public class AIBrainPortalFunctionDetailVo implements Serializable {

    private Long id;

    private String code;

    private String name;

    /**
     * 图标地址，来自 {@code function_detail.icon}。
     */
    private String icon;

    private String description;

    /**
     * 首页功能分类名称；未绑定时可能为空串（与 {@link FunctionDetailVo#getHomepageFunctionNameStr()} 一致）。
     */
    private String homepageFunctionNameStr;

    private Long homepageFunctionId;

    private String homepageFunctionCode;

    /**
     * 功能介绍，来自 {@code function_property.introduce}。
     */
    private String introduce;

    /**
     * 生命周期状态，来自 {@code function_detail.state}。
     */
    private Integer state;

    /**
     * 技能创建状态，来自 {@code function_detail.create_state}。
     */
    private Integer createState;

    /**
     * 数据集取数方式，来自 {@code function_detail.dataset_fetch_mode}。
     */
    private Integer datasetFetchMode;

    /**
     * 标准流程 Markdown，来自 {@code function_property.process_desc}。
     */
    private String processDesc;

    @Serial
    private static final long serialVersionUID = 1719458850003L;
}
