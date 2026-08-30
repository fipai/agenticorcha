package com.nxin.chatbot.digital.support;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code general_skills_info} 批量下发前的冲突消解：按 {@code skill_english_name} 分组，
 * 同组内按 {@link #OWNER_TYPE_KEEP_PRIORITY} 列表顺序保留一条（越靠前越优先），其余剔除。
 * <p>扩展新归属类型时调整 {@link #OWNER_TYPE_KEEP_PRIORITY} 顺序即可。</p>
 */
public final class GeneralSkillsMetaMergeRules {

    /**
     * owner_type 保留优先级列表：下标越小（越靠前）越优先；未收录的类型视为最低优先级。
     */
    private static final List<Integer> OWNER_TYPE_KEEP_PRIORITY = List.of(
        ConstantsSystem.FUNCTION_OWNER_TYPE_USER,
        ConstantsSystem.FUNCTION_OWNER_TYPE_ENTERPRISE,
        ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM
    );

    private static final Map<Integer, Integer> OWNER_TYPE_RANK = buildOwnerTypeRankMap();

    private GeneralSkillsMetaMergeRules() {
    }

    /**
     * 按入参顺序返回消解后的列表；{@code skill_english_name} 为空时不参与同名冲突判断。
     */
    public static List<FunctionSkillMetaInfo> resolveByEnglishName(List<FunctionSkillMetaInfo> orderedMetas) {
        if (orderedMetas == null || orderedMetas.isEmpty()) {
            return List.of();
        }
        // 1. 单次扫描：同名 english_name 当场决胜负，输家 functionId 记入排除集
        Map<String, FunctionSkillMetaInfo> bestByEnglishName = new HashMap<>();
        Set<Long> excludedFunctionIds = new HashSet<>();
        for (FunctionSkillMetaInfo meta : orderedMetas) {
            if (meta == null) {
                continue;
            }
            String englishName = englishNameKey(meta);
            if (englishName == null) {
                continue;
            }
            FunctionSkillMetaInfo incumbent = bestByEnglishName.putIfAbsent(englishName, meta);
            if (incumbent == null) {
                continue;
            }
            if (ownerTypeRank(meta) < ownerTypeRank(incumbent)) {
                addExclude(excludedFunctionIds, incumbent.getFunctionId());
                bestByEnglishName.put(englishName, meta);
            } else {
                addExclude(excludedFunctionIds, meta.getFunctionId());
            }
        }
        if (excludedFunctionIds.isEmpty()) {
            return copyNonNull(orderedMetas);
        }
        // 2. 按原顺序过滤被排除项
        List<FunctionSkillMetaInfo> result = new ArrayList<>(orderedMetas.size() - excludedFunctionIds.size());
        for (FunctionSkillMetaInfo meta : orderedMetas) {
            if (meta == null) {
                continue;
            }
            Long functionId = meta.getFunctionId();
            if (functionId != null && excludedFunctionIds.contains(functionId)) {
                continue;
            }
            result.add(meta);
        }
        return result;
    }

    private static List<FunctionSkillMetaInfo> copyNonNull(List<FunctionSkillMetaInfo> orderedMetas) {
        List<FunctionSkillMetaInfo> result = new ArrayList<>(orderedMetas.size());
        for (FunctionSkillMetaInfo meta : orderedMetas) {
            if (meta != null) {
                result.add(meta);
            }
        }
        return result;
    }

    private static void addExclude(Set<Long> excludedFunctionIds, Long functionId) {
        if (functionId != null) {
            excludedFunctionIds.add(functionId);
        }
    }

    private static String englishNameKey(FunctionSkillMetaInfo meta) {
        String englishName = meta.getSkillEnglishName();
        if (StringUtils.isBlank(englishName)) {
            return null;
        }
        return englishName.trim();
    }

    private static Map<Integer, Integer> buildOwnerTypeRankMap() {
        Map<Integer, Integer> rankMap = new HashMap<>(OWNER_TYPE_KEEP_PRIORITY.size());
        for (int i = 0; i < OWNER_TYPE_KEEP_PRIORITY.size(); i++) {
            rankMap.put(OWNER_TYPE_KEEP_PRIORITY.get(i), i);
        }
        return Map.copyOf(rankMap);
    }

    /** 在 {@link #OWNER_TYPE_KEEP_PRIORITY} 中的下标，越小越优先；未收录返回 {@link Integer#MAX_VALUE}。 */
    private static int ownerTypeRank(FunctionSkillMetaInfo meta) {
        Integer ownerType = meta.getOwnerType();
        if (ownerType == null) {
            ownerType = ConstantsSystem.FUNCTION_OWNER_TYPE_SYSTEM;
        }
        return OWNER_TYPE_RANK.getOrDefault(ownerType, Integer.MAX_VALUE);
    }
}
