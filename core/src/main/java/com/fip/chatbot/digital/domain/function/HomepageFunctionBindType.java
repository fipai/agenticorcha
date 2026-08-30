package com.nxin.chatbot.digital.domain.function;

/**
 * 首页功能分类扩展绑定类型（homepage_function_binding.bind_type）。
 */
public final class HomepageFunctionBindType {

    /**
     * 应用市场规格
     */
    public static final int MARKET_SPEC = 1;

    /**
     * 所属分组：bind_value 为「技能分类的分组」对应 {@code homepage_function.id} 的十进制字符串
     */
    public static final int CLASSIFICATION_GROUP = 2;

    /**
     * 参与「全库 bind_value 去重聚合 + Redis」的 bind_type；新增类型时同步扩展，便于写路径批量失效。
     */
    public static final int[] BIND_TYPES_FOR_DISTINCT_AGGREGATE = {MARKET_SPEC};

    private HomepageFunctionBindType() {
    }
}
