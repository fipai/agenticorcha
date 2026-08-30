package com.nxin.chatbot.digital.service.function;

import java.util.List;

/**
 * 首页功能分类扩展绑定（homepage_function_binding）相关能力聚合。
 */
public interface HomepageFunctionBindingService {

    /**
     * 按 bind_type 查询全库去重的 bind_value 列表（内部 Redis，默认 TTL 见配置）。
     *
     * @param bindType 绑定类型，参见 {@link com.nxin.chatbot.digital.domain.function.HomepageFunctionBindType}
     * @return 去重后的编码列表，不会为 null
     */
    List<String> getDistinctBindValues(int bindType);

    /**
     * 清除某 bind_type 的全量去重列表缓存（绑定数据变更后调用）。
     *
     * @param bindType 绑定类型
     */
    void evictDistinctBindValues(int bindType);

    /**
     * 清除当前所有参与聚合缓存的 bind_type（删除某首页功能下全部绑定时调用）。
     */
    void evictDistinctBindValuesForAllTrackedTypes();
}
