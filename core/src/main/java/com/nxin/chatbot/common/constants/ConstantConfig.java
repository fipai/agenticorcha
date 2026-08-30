package com.nxin.chatbot.common.constants;

import com.ctrip.framework.apollo.ConfigService;
import org.springframework.context.annotation.Configuration;

/**
 * 配置常量
 *
 * @author sunlingjun
 * @date 2022/02/19 10:09
 **/
@Configuration
public class  ConstantConfig {

    public static final String APP_ID = ConfigService.getAppConfig().getProperty("app.id", null);
    public static final String APP_SECRET = ConfigService.getAppConfig()
        .getProperty("app.secret", null);

    /**
     * 获取已授权集团或企业列表接口---用户切换平台
     */
    public static final String QLW_USER_POWER_ENTER_BY_TAG_LIST = ConfigService.getAppConfig()
        .getProperty("qlw.user.power.enter.by.tag.list",
            "http://open.i.nxin.com/inner/api/nxin.permission.user.power.enterbytag.list/1.0?open_req_src=agenticorcha-console-service&tagid=2302091727400000109&userid=");

    public static final String QLW_PERMISSION_MENU_LIST = ConfigService.getAppConfig()
        .getProperty("qlw.permission.menu.list",
            "https://open.t.nxin.com/api/nxin.permission.permission.menulist.get/1.0?boid=%s&enterpriseid=%s&iplat=128&tagids=2302091727400000109");

    /**
     * 架构权限树（开放平台 GET），仅路径不含 query；调用时拼接 group_id、domain，且须携带门户 Cookie。
     */
    public static final String OPEN_ARCHITECTURE_PRIVILEGES_LIST = "/api/nxin.architecture.privileges.list/1.0";

    /**
     * 架构 PDPI 令牌（开放平台 GET），仅路径不含 query；与 {@link #GATEWAY_URL} 拼接，须携带门户 Cookie。
     * <p>query：{@code e}、{@code m}、{@code g}、{@code open_req_src} 由调用方或 {@link #OPEN_ARCHITECTURE_PDPI_DEFAULT_M} 等配置提供。</p>
     */
    public static final String OPEN_ARCHITECTURE_PDPI_PATH = "/api/nxin.architecture.pdpi/1.0";

    /**
     * 阈值
     */
    public static final Double THRESHOLD_VALUE = ConfigService.getAppConfig().getDoubleProperty("threshold.value", 15d);

    /**
     * 两个小时 1000*60*60*2
     */
    public static final long TWO_HOUR = 7200000;

    /**
     * 查询metabase接口元数据guid
     */
    public static final String METABASE_METADATA_GUID = ConfigService.getAppConfig()
            .getProperty("metabase.metadata.guid", "89b20785-a497-11ee-b8cb-9c37f40edd04");
    /**
     * 查询metabase接口列表guid
     */
    public static final String METABASE_LIST_GUID = ConfigService.getAppConfig()
            .getProperty("metabase.list.guid", "D5A11DBF-88E2-41C8-8921-10020650DBD4");


    /**
     * ApiSet（RS/ED）服务根地址，不含尾斜杠；用于 {@code GET /apiset/batch} 等。
     * <p>示例见 doc/apiset-fetch-batch-api.md（农信 RS、养猪大脑 ED 测试/生产域名）。</p>
     */
    public static final String APISET_BASE_URL = ConfigService.getAppConfig().getProperty("apiset.base-url", "");

    /**
     * 网关地址
     */
    public static final String GATEWAY_URL = ConfigService.getAppConfig()
            .getProperty("gateway.domain", "");

    /**
     * 网关地址(内网)
     */
    public static final String GATEWAY_INNER_URL = ConfigService.getAppConfig()
            .getProperty("gateway.inner.url", "");


    public static final String EXEC_SCRIPT_URL = ConfigService.getAppConfig()
        .getProperty("script.url", "");

    /**
     * 网关appId
     */
    public static final String GATEWAY_APP_ID = ConfigService.getAppConfig().getProperty("gateway.appId", null);
    /**
     * 网关接口调用秘钥
     */
    public static final String GATEWAY_APP_SECRET = ConfigService.getAppConfig().getProperty("gateway.appSecret", null);
    /**
     * 基础服务域名
     */
    public static final String BASIC_SERVICE_DOMAIN = ConfigService.getAppConfig().getProperty("basicservice.domain", null);
    public static String USERCENTER_KEY = ConfigService.getAppConfig().getProperty("usercenter.key","");
    // AES 加密基本信息
    public static String AES_KEY = ConfigService.getAppConfig().getProperty("aes.key","8e7f9d2c4a6b8c0d1e3f5a7b9c8d0e2f");
    public static String AES_IV = ConfigService.getAppConfig().getProperty("aes.iv","1a2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d");

    public static final int CONTENT_TYPE_FORM = 2;

    /**
     * UniSphere 服务根地址（不含尾斜杠，如 http://host:8080）。
     * <p>对应文档「UniSphere 发布目标地址」；{@link #registerFunction} 等 Cookie/Authorization 通道使用。</p>
     */
    public static final String UNISPHERE_BASE_URL = ConfigService.getAppConfig().getProperty("unisphere.base-url", "");

    /**
     * 默认系统（chatbot和行情宝）
     */
    public static final Long DEFAULT_PLATFORM = 1L;

}
