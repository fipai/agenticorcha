package com.nxin.chatbot.enterprise.support;

import com.nxin.chatbot.enterprise.bizenv.BizEnvSession;
import com.nxin.chatbot.enterprise.bizenv.BizEnvTokenService;
import com.nxin.chatbot.enterprise.param.EnterpriseBizEnvParam;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 解析企业端业务环境：<b>只认</b>{@link BizEnvTokenService#HEADER_BIZ_ENV_TOKEN}。
 * <p>2026-08-12 拍板 A-02：禁止离散 {@code X-Enterprise-Id} 等头 / query / body 回退。
 */
@Component
public class EnterpriseContextResolver {

    @Resource
    private BizEnvTokenService bizEnvTokenService;

    public EnterpriseOrgContext resolveRequired(HttpServletRequest request, EnterpriseBizEnvParam bodyEnv) {
        EnterpriseOrgContext fromToken = resolveFromBizEnvToken(request);
        if (fromToken != null) {
            return fromToken;
        }
        throw new EnterpriseContextMissingException(
            "缺少业务环境：请传请求头 " + BizEnvTokenService.HEADER_BIZ_ENV_TOKEN
                + "（Bearer <bizEnvToken>），先调用 POST /api/ent/v1/biz-env/token 签发");
    }

    public EnterpriseOrgContext resolveRequired(HttpServletRequest request,
        Long bodyEnterpriseId, Long bodyGroupId) {
        return resolveRequired(request, new EnterpriseBizEnvParam());
    }

    public EnterpriseOrgContext resolveRequired(HttpServletRequest request,
        Long bodyEnterpriseId, Long bodyGroupId, String bodyFactoryId, Integer bodySystems) {
        return resolveRequired(request, new EnterpriseBizEnvParam());
    }

    /**
     * 仅用于从 Map 组装签发入参等非菜单路径；菜单接口不得用此绕过 Token。
     */
    public EnterpriseBizEnvParam fromMap(Map<String, Object> map) {
        EnterpriseBizEnvParam env = new EnterpriseBizEnvParam();
        if (map == null || map.isEmpty()) {
            return env;
        }
        Object nested = map.get(com.nxin.chatbot.enterprise.EnterpriseConstants.BODY_BIZ_ENV);
        if (nested instanceof Map<?, ?> nestedMap) {
            env.setEnterpriseId(toStringVal(nestedMap.get(com.nxin.chatbot.enterprise.EnterpriseConstants.PARAM_ENTERPRISE_ID)));
            env.setGroupId(toStringVal(nestedMap.get(com.nxin.chatbot.enterprise.EnterpriseConstants.PARAM_GROUP_ID)));
            env.setFactoryId(toStringVal(nestedMap.get(com.nxin.chatbot.enterprise.EnterpriseConstants.PARAM_FACTORY_ID)));
            env.setSystems(toInt(nestedMap.get(com.nxin.chatbot.enterprise.EnterpriseConstants.PARAM_SYSTEMS)));
            return env;
        }
        env.setEnterpriseId(toStringVal(map.get(com.nxin.chatbot.enterprise.EnterpriseConstants.PARAM_ENTERPRISE_ID)));
        env.setGroupId(toStringVal(map.get(com.nxin.chatbot.enterprise.EnterpriseConstants.PARAM_GROUP_ID)));
        env.setFactoryId(toStringVal(map.get(com.nxin.chatbot.enterprise.EnterpriseConstants.PARAM_FACTORY_ID)));
        env.setSystems(toInt(map.get(com.nxin.chatbot.enterprise.EnterpriseConstants.PARAM_SYSTEMS)));
        return env;
    }

    private EnterpriseOrgContext resolveFromBizEnvToken(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String raw = request.getHeader(BizEnvTokenService.HEADER_BIZ_ENV_TOKEN);
        String jwt = extractBearer(raw);
        if (StringUtils.isBlank(jwt)) {
            return null;
        }
        BizEnvSession session = bizEnvTokenService.verifyToken(jwt);
        if (session == null) {
            throw new EnterpriseContextMissingException("业务环境 Token 无效或已过期，请重新签发");
        }
        Long enterpriseId = parseLong(session.getEnterpriseId());
        Long groupId = parseLong(session.getGroupId());
        if (enterpriseId == null || groupId == null) {
            throw new EnterpriseContextMissingException("业务环境 Token 缺少 enterpriseId/groupId");
        }
        return new EnterpriseOrgContext(enterpriseId, groupId, session.getFactoryId(),
            session.getSystems(), session.getFactoryKey());
    }

    private static String extractBearer(String header) {
        if (StringUtils.isBlank(header)) {
            return null;
        }
        String v = header.trim();
        if (v.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return v.substring(7).trim();
        }
        return v;
    }

    private static Long parseLong(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer parseInt(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer toInt(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof Number n) {
            return n.intValue();
        }
        return parseInt(String.valueOf(o));
    }

    private static String toStringVal(Object o) {
        if (o == null) {
            return null;
        }
        String s = String.valueOf(o).trim();
        return s.isEmpty() || "0".equals(s) ? null : s;
    }
}
