package com.nxin.chatbot.usagequota.support;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.usagequota.UsageQuotaConstants;
import org.apache.commons.lang3.StringUtils;

/**
 * 企业端数字人属性管理开关（存 org_tenant_system_config.attr_switches_json）。
 */
public final class AttrSwitchesHelper {

    public static final String KB_ZSK = "ZSK";
    public static final String KB_RAGFLOW = "Ragflow";

    private AttrSwitchesHelper() {
    }

    public static JSONObject defaults() {
        JSONObject o = new JSONObject();
        // 配额总开关：默认开；新版权限可关，也可手动打开
        o.put("quotaEnabled", true);
        o.put("channelEnabled", true);
        o.put("voiceEnabled", true);
        o.put("voiceType", null);
        o.put("voiceId", null);
        o.put("knowledgeEnabled", true);
        o.put("kbType", KB_ZSK);
        o.put("mcpEnabled", false);
        o.put("skillEnabled", true);
        return o;
    }

    public static String defaultsJson() {
        return defaults().toJSONString();
    }

    public static JSONObject parseOrDefault(String json) {
        if (StringUtils.isBlank(json) || "{}".equals(json.trim())) {
            return defaults();
        }
        try {
            JSONObject o = JSON.parseObject(json);
            if (o == null) {
                return defaults();
            }
            JSONObject d = defaults();
            for (String key : d.keySet()) {
                if (!o.containsKey(key)) {
                    o.put(key, d.get(key));
                }
            }
            return o;
        } catch (RuntimeException e) {
            return defaults();
        }
    }

    public static String normalizeKbType(String kbType) {
        if (KB_RAGFLOW.equalsIgnoreCase(kbType) || "ragflow".equalsIgnoreCase(kbType)) {
            return KB_RAGFLOW;
        }
        return KB_ZSK;
    }

    public static boolean isLegacy(String permissionMode) {
        return !UsageQuotaConstants.PERMISSION_DATA_SPACE.equalsIgnoreCase(
            StringUtils.defaultString(permissionMode).trim());
    }

    /** 是否启用配额：读 attr_switches.quotaEnabled，缺省 true */
    public static boolean isQuotaEnabled(String attrSwitchesJson) {
        JSONObject o = parseOrDefault(attrSwitchesJson);
        Boolean enabled = o.getBoolean("quotaEnabled");
        return enabled == null || enabled;
    }
}
