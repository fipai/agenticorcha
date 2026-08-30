package com.nxin.chatbot.usagequota;

/**
 * 用量控额 / 开通作用域与指标常量。
 * <p>scope_type 对齐 D01：{@code GROUP} / {@code ENTERPRISE}（早期设计稿 BLOC 已废弃）。
 */
public final class UsageQuotaConstants {

    private UsageQuotaConstants() {
    }

    public static final String SCOPE_GROUP = "GROUP";
    public static final String SCOPE_ENTERPRISE = "ENTERPRISE";

    public static final String METRIC_REQUEST_COUNT = "REQUEST_COUNT";
    public static final String METRIC_TOKEN_TOTAL = "TOKEN_TOTAL";

    public static final String WINDOW_DAY = "DAY";
    public static final String WINDOW_MONTH = "MONTH";
    /** 累计总额（不按日/月重置） */
    public static final String WINDOW_TOTAL = "TOTAL";

    public static final String POLICY_REJECT = "REJECT";
    public static final String POLICY_NOTIFY_ONLY = "NOTIFY_ONLY";

    public static final int STATUS_ACTIVE = 1;
    public static final int STATUS_INACTIVE = 0;

    public static final String QUOTA_GRANTED = "GRANTED";
    public static final String QUOTA_PENDING = "PENDING_QUOTA";

    public static final String MENU_PKG_BRAIN_ONLY = "PKG_BRAIN_ONLY";

    /** 测试/试用默认产品 ID（大脑-only） */
    public static final String DEFAULT_PRODUCT_CODE = "2608060929265766701";

    public static final String APOLLO_DEFAULT_PRODUCT_CODE = "chatbot.privatization.default-product-code";

    public static final String HUMAN_INIT_PENDING = "PENDING";
    public static final String HUMAN_INIT_DONE = "DONE";
    public static final String HUMAN_INIT_FAILED = "FAILED";

    public static final String PERMISSION_LEGACY = "legacy";
    public static final String PERMISSION_DATA_SPACE = "data-space";

    /** 配额包方案：按次 */
    public static final String SCHEME_REQUEST = "REQUEST";
    /** 配额包方案：按 Token */
    public static final String SCHEME_TOKEN = "TOKEN";

    /** 配额包来源：平台授额 */
    public static final String SOURCE_PLATFORM = "PLATFORM";
    /** 配额包来源：用户购买 */
    public static final String SOURCE_PURCHASE = "PURCHASE";
    /** 配额包来源：试用 */
    public static final String SOURCE_TRIAL = "TRIAL";

    /** 首包默认优先级 */
    public static final int PACKAGE_PRIORITY_DEFAULT = 100;
    /** 追加包优先级步长 */
    public static final int PACKAGE_PRIORITY_STEP = 10;

    /*======== 应用市场 openfree.manage ========*/

    /** 租赁模式（默认） */
    public static final String APP_MARKET_PRICE_MODE_LEASE = "2204211417040000109";
    /** 授权模式 */
    public static final String APP_MARKET_PRICE_MODE_AUTH = "2204211416520000109";
    /** 开通方式：人工 */
    public static final int APP_MARKET_IS_FLAG_MANUAL = 0;
    /** OpenType：企业（默认） */
    public static final int APP_MARKET_OPEN_TYPE_ENTERPRISE = 0;
    /** OpenType：个人 */
    public static final int APP_MARKET_OPEN_TYPE_PERSON = 1;
    /** 非免费默认开通天数 */
    public static final int APP_MARKET_DEFAULT_TRIAL_DAY = 365;

    /** 产品开通：免费 */
    public static final int PRODUCT_IS_FREE = 1;
    /** 产品开通：付费/计期 */
    public static final int PRODUCT_NOT_FREE = 0;
}
