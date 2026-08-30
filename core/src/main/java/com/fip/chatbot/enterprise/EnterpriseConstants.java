package com.nxin.chatbot.enterprise;

import com.nxin.chatbot.enterprise.bizenv.BizEnvTokenService;

/**
 * 企业端（爱思编排台）约定常量。
 * <p>业务环境<b>只</b>使用 {@link BizEnvTokenService#HEADER_BIZ_ENV_TOKEN}（2026-08-12 A-02）。
 * 下列离散头常量保留仅作历史文档对照，Resolver 已不再读取。
 */
public final class EnterpriseConstants {

    private EnterpriseConstants() {
    }

    /** @deprecated 企业端菜单禁止离散头，只认 {@link BizEnvTokenService#HEADER_BIZ_ENV_TOKEN} */
    @Deprecated
    public static final String HEADER_ENTERPRISE_ID = "X-Enterprise-Id";

    /** @deprecated 见 {@link #HEADER_ENTERPRISE_ID} */
    @Deprecated
    public static final String HEADER_GROUP_ID = "X-Group-Id";

    /** @deprecated 见 {@link #HEADER_ENTERPRISE_ID} */
    @Deprecated
    public static final String HEADER_FACTORY_ID = "X-Factory-Id";

    /** @deprecated 见 {@link #HEADER_ENTERPRISE_ID} */
    @Deprecated
    public static final String HEADER_SYSTEMS = "X-Systems";

    public static final String PARAM_ENTERPRISE_ID = "enterpriseId";
    public static final String PARAM_GROUP_ID = "groupId";
    public static final String PARAM_FACTORY_ID = "factoryId";
    public static final String PARAM_SYSTEMS = "systems";
    public static final String PARAM_FACTORY_KEY = "factoryKey";
    public static final String BODY_BIZ_ENV = "bizEnv";

    public static final String APOLLO_TEMPLATE_HUMAN_CODE = "chatbot.enterprise.template-human-code";
    public static final String DEFAULT_TEMPLATE_HUMAN_CODE = "dh02026042817560001";
}
