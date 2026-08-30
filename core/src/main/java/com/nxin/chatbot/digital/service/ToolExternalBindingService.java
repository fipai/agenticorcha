package com.nxin.chatbot.digital.service;

import java.util.Collection;
import java.util.Map;

/**
 * 工具外部资源绑定（tool_external_binding）Service。
 */
public interface ToolExternalBindingService {

    /**
     * 按主键物理删除一行。
     */
    void deleteById(Long id);

    /**
     * 按 external_id 批量反查有效 UniSphere 绑定对应的本地工具 id（skill_detail.id）；
     * 仅返回 {@code skill_detail.status=1}（已启用）的绑定。
     *
     * @return key=external_id，value=tool_id；无绑定或已下线的不出现在 map 中
     */
    Map<String, Long> loadActiveToolIdByExternalIds(Collection<String> externalIds);

    /**
     * 绑定写库后失效对应 externalId 的反查缓存。
     */
    void evictActiveBindingCacheForExternalId(byte bindingType, String externalId);
}
