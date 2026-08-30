package com.nxin.chatbot.digital.support;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import org.apache.commons.lang3.StringUtils;

import java.util.List;

/**
 * 企业技能（ownerType=3）下发时强制用 {@code proxy_url} 覆盖工具 {@code url}。
 */
public final class EnterpriseSkillMetaProxySupport {

    private EnterpriseSkillMetaProxySupport() {
    }

    public static void forceProxyUrlForEnterpriseSkills(List<FunctionSkillMetaInfo> metas) {
        if (metas == null || metas.isEmpty()) {
            return;
        }
        for (FunctionSkillMetaInfo meta : metas) {
            if (meta == null || !ConstantsSystem.isFunctionOwnerEnterprise(meta.getOwnerType())) {
                continue;
            }
            rewriteSkillMetaListUrlToProxy(meta);
        }
    }

    static void rewriteSkillMetaListUrlToProxy(FunctionSkillMetaInfo meta) {
        JSONArray list = meta.getSkillMetaList();
        if (list == null || list.isEmpty()) {
            return;
        }
        JSONArray rewritten = new JSONArray(list.size());
        for (int i = 0; i < list.size(); i++) {
            JSONObject item = list.getJSONObject(i);
            if (item == null) {
                continue;
            }
            JSONObject copy = new JSONObject(item);
            String proxyUrl = copy.getString("proxy_url");
            if (StringUtils.isNotBlank(proxyUrl)) {
                copy.put("url", proxyUrl);
            }
            rewritten.add(copy);
        }
        meta.setSkillMetaList(rewritten);
    }
}
