package com.nxin.chatbot.common.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 企业功能树 / 权限树节点处理工具。
 */
@Slf4j
public final class ArchitectureEnterpriseTreeUtils {

    private static final String JSON_CATEGORY_ID = "category_id";

    private ArchitectureEnterpriseTreeUtils() {
    }

    /**
     * 企业功能树接口在传 {@code category_id} 时会返回该挂载根节点本身；门户与权限中心模式对齐时，
     * 需剥掉该根，将其一层 {@code children} 提升为顶层。
     *
     * @param roots      下游 {@code data} 树
     * @param categoryId query {@code category_id}（通常为 Apollo {@code functionCategoryRels}）
     * @return 剥根后的树；{@code categoryId} 为空、无匹配根或未剥除时返回原列表
     */
    public static List<JSONObject> removeConfiguredCategoryRoot(List<JSONObject> roots, String categoryId) {
        String rootId = StringUtils.trimToNull(categoryId);
        if (CollectionUtils.isEmpty(roots) || rootId == null) {
            return roots;
        }
        StripResult stripById = stripMatchingRoots(roots, rootId);
        if (stripById.removed()) {
            return stripById.roots();
        }
        // 传 category_id 且仅一个顶层 category 时，视为挂载包装根（下游 id 与配置不一致时的兜底）
        if (roots.size() == 1) {
            JSONObject sole = roots.get(0);
            if (isCategoryNode(sole)) {
                List<JSONObject> hoisted = hoistCategoryChildren(sole);
                log.info("removeConfiguredCategoryRoot() 单顶层 category 兜底剥根, configuredCategoryId={}, nodeId={}",
                    rootId, resolveNodeId(sole));
                return hoisted;
            }
        }
        log.warn("removeConfiguredCategoryRoot() 未匹配到挂载根, configuredCategoryId={}, topLevelSize={}", rootId,
            roots.size());
        return roots;
    }

    private record StripResult(List<JSONObject> roots, boolean removed) {}

    private static StripResult stripMatchingRoots(List<JSONObject> roots, String rootId) {
        List<JSONObject> out = new ArrayList<>();
        boolean removed = false;
        for (JSONObject root : roots) {
            if (root == null) {
                continue;
            }
            if (!rootId.equals(StringUtils.trimToEmpty(resolveNodeId(root)))) {
                out.add(root);
                continue;
            }
            removed = true;
            out.addAll(hoistCategoryChildren(root));
        }
        return new StripResult(removed ? out : roots, removed);
    }

    private static List<JSONObject> hoistCategoryChildren(JSONObject categoryNode) {
        JSONArray children = categoryNode.getJSONArray(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN);
        if (children == null || children.isEmpty()) {
            return new ArrayList<>();
        }
        List<JSONObject> out = new ArrayList<>(children.size());
        for (int i = 0; i < children.size(); i++) {
            JSONObject child = children.getJSONObject(i);
            if (child != null) {
                out.add(child);
            }
        }
        return out;
    }

    private static boolean isCategoryNode(JSONObject node) {
        if (node == null) {
            return false;
        }
        String nodeType = node.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE);
        if (StringUtils.isNotBlank(nodeType)) {
            return ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY.equalsIgnoreCase(nodeType.trim());
        }
        String camelType = StringUtils.trimToNull(node.getString(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE_CAMEL));
        return camelType != null
            && ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY.equalsIgnoreCase(camelType);
    }

    private static String resolveNodeId(JSONObject node) {
        if (node == null) {
            return null;
        }
        Object id = node.get(ConstantsSystem.ARCHITECTURE_TREE_JSON_ID);
        if (id != null) {
            return String.valueOf(id);
        }
        Object categoryId = node.get(JSON_CATEGORY_ID);
        return categoryId == null ? null : String.valueOf(categoryId);
    }
}
