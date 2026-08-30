package com.nxin.chatbot.common.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

class ArchitectureEnterpriseTreeUtilsTest {

    @Test
    void removeConfiguredCategoryRoot_shouldHoistChildrenWhenIdMatches() {
        JSONObject child = categoryNode("sub-1", "分析");
        JSONObject mountRoot = categoryNode("mount-root", "挂载根");
        mountRoot.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray(child));

        List<JSONObject> out =
            ArchitectureEnterpriseTreeUtils.removeConfiguredCategoryRoot(List.of(mountRoot), "mount-root");

        Assertions.assertEquals(1, out.size());
        Assertions.assertEquals("sub-1", out.get(0).getString("id"));
    }

    @Test
    void removeConfiguredCategoryRoot_shouldFallbackWhenSingleCategoryAndIdMismatch() {
        JSONObject child = categoryNode("sub-1", "分析");
        JSONObject mountRoot = categoryNode("api-wrapper-id", "挂载根");
        mountRoot.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray(child));

        List<JSONObject> out =
            ArchitectureEnterpriseTreeUtils.removeConfiguredCategoryRoot(List.of(mountRoot), "configured-mount-id");

        Assertions.assertEquals(1, out.size());
        Assertions.assertEquals("sub-1", out.get(0).getString("id"));
    }

    @Test
    void removeConfiguredCategoryRoot_shouldMatchCategoryIdField() {
        JSONObject child = categoryNode("sub-1", "分析");
        JSONObject mountRoot = new JSONObject();
        mountRoot.put(JSON_CATEGORY_ID, "mount-root");
        mountRoot.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE,
            ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY);
        mountRoot.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray(child));

        List<JSONObject> out =
            ArchitectureEnterpriseTreeUtils.removeConfiguredCategoryRoot(List.of(mountRoot), "mount-root");

        Assertions.assertEquals(1, out.size());
        Assertions.assertEquals("sub-1", out.get(0).getString("id"));
    }

    @Test
    void removeConfiguredCategoryRoot_shouldKeepOriginalWhenMultipleRootsAndNoMatch() {
        JSONObject root1 = categoryNode("a", "A");
        JSONObject root2 = categoryNode("b", "B");

        List<JSONObject> input = List.of(root1, root2);
        List<JSONObject> out = ArchitectureEnterpriseTreeUtils.removeConfiguredCategoryRoot(input, "mount-root");

        Assertions.assertSame(input, out);
    }

    private static JSONObject categoryNode(String id, String name) {
        JSONObject node = new JSONObject();
        node.put("id", id);
        node.put("name", name);
        node.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_NODE_TYPE,
            ConstantsSystem.ARCHITECTURE_TREE_NODE_TYPE_CATEGORY);
        node.put(ConstantsSystem.ARCHITECTURE_TREE_JSON_CHILDREN, new JSONArray());
        return node;
    }

    private static final String JSON_CATEGORY_ID = "category_id";
}
