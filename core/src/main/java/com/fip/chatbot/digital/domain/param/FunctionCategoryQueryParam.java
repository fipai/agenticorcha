package com.nxin.chatbot.digital.domain.param;

import lombok.Data;

/**
 * 按技能分类编码查询 function 精简列表（门户）。
 */
@Data
public class FunctionCategoryQueryParam {

    /**
     * 对应 {@code function_category.category_code}
     */
    private String categoryCode;

    /**
     * 与 {@link com.nxin.chatbot.digital.dto.FunctionDetailRecord#isFarmFunction()} 同义：{@code true} 场级全量；{@code false} 或未传为非场（不返回场级功能）。
     */
    private Boolean isFarm;}
