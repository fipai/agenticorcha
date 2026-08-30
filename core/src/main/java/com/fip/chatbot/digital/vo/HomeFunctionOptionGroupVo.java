package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * AI 大脑首页可 @ 技能选项：按 {@link FunctionDetailVo#getHomepageFunctionNameStr()} 聚合后的分组。
 */
@Data
public class HomeFunctionOptionGroupVo implements Serializable {

    /**
     * 首页功能分类名称（与 {@link FunctionDetailVo#homepageFunctionNameStr} 语义一致；空串表示未配置或空白）。
     */
    private String homepageFunctionNameStr;

    /**
     * 首页功能分类 ID（与 {@link FunctionDetailVo#homepageFunctionId} 语义一致）。
     */
    private Long homepageFunctionId;

    /**
     * 首页功能分类编码（与 {@link FunctionDetailVo#homepageFunctionCode} 语义一致）。
     */
    private String homepageFunctionCode;

    /**
     * 该分类下的技能列表（组内顺序与全量列表排序规则一致）。
     */
    private List<FunctionDetailVo> list;

    @Serial
    private static final long serialVersionUID = 1719458850001L;
}
