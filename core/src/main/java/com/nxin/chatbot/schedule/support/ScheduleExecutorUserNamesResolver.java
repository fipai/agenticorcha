package com.nxin.chatbot.schedule.support;

import com.nxin.chatbot.common.utils.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 合并 {@code executorUserName} 与 {@code executorUserNames}，并按 {@link ScheduleExecutorUserIdsResolver} 去重后的 ID 顺序输出姓名列表。
 */
public final class ScheduleExecutorUserNamesResolver {

    private ScheduleExecutorUserNamesResolver() {
    }

    public static List<String> resolve(
            List<String> executorUserNames,
            String executorUserName,
            List<Long> executorUserIds,
            Long executorUserId,
            List<Long> resolvedUserIds) {
        if (resolvedUserIds == null || resolvedUserIds.isEmpty()) {
            return List.of();
        }
        Map<Long, String> nameById = new LinkedHashMap<>();
        if (executorUserId != null && StringUtils.isNotBlank(executorUserName)) {
            nameById.put(executorUserId, executorUserName.trim());
        }
        if (executorUserIds != null && executorUserNames != null) {
            for (int i = 0; i < executorUserIds.size(); i++) {
                Long id = executorUserIds.get(i);
                if (id == null || i >= executorUserNames.size()) {
                    continue;
                }
                String name = executorUserNames.get(i);
                if (StringUtils.isNotBlank(name)) {
                    nameById.putIfAbsent(id, name.trim());
                }
            }
        }
        List<String> result = new ArrayList<>(resolvedUserIds.size());
        for (Long id : resolvedUserIds) {
            result.add(nameById.getOrDefault(id, ""));
        }
        return result;
    }
}
