package com.nxin.common.constants;

import com.ctrip.framework.apollo.ConfigService;

/**
 * @author sunlingjun 2021
 */
public class Constants {

    public static final String BASE_PHOTO_URL = ConfigService.getAppConfig().getProperty("config.file.server.domain", null);


    public static final int SUCCESS = 0;
    public static final int FAIL = -1;
    public static final String SUCCESS_MSG = "OK";
    public static final String FAIL_MSG = "FAIL";
    public static final String UN_LOGIN = "未登录";
    public static final Integer UN_LOGIN_CODE = 10011;
    /** 请求参数或来源不合法（如 X-System-Host 不在白名单） */
    public static final String ILLEGAL_REQUEST = "非法请求";
    public static final Integer ILLEGAL_REQUEST_CODE = 10012;

    public static final int HTTP_SUCCESS_STATUS = 200;

    public static final String CODE = "code";
    public static final String DATA = "data";
    public static final String PAGE_INFO = "pageInfo";

    public static final String CONTENT_TYPE = "Content-Type";

    public static final String APPLICATION_JSON = "application/json";

    /**
     * 默认超时设置
     */
    public static final int DEFAULT_TIMEOUT = 5000;
    /**
     * 双横线
     */
    public static final String DOUBLE_LINES_SIGN = "--";


    /**
     * 逗号分隔符
     */
    public static final String SEPARATOR_COMMA = ",";
    public static final String SEPARATOR_FULL_STOP = ".";
    public static final String SEPARATOR_QUESTION = "?";
    public static final String SEPARATOR_EQUAL = "=";
    public static final String SEPARATOR_AND = "&";

    public static final int ZERO = 0;
    public static final int ONE = 1;
    public static final int TWO = 2;
    public static final int THREE = 3;

    public static final String ZERO_STR = "0";
    public static final String ONE_STR = "1";
    public static final String TWO_STR = "2";
    public static final String THREE_STR = "3";

    /**
     * 状态（TRUE-正常）
     */
    public static final Boolean STATUS_TRUE = Boolean.TRUE;
    /**
     * 状态 FALSE-删除
     */
    public static final Boolean STATUS_FALSE = Boolean.FALSE;


    public static final Integer ERROR_CODE_1024 = -1024;
    /**
     * 是否为系统默认（是）
     */
    public static final String YES = "Y";

    /**
     * 是否菜单外链（是）
     */
    public static final int YES_FRAME = 1;

    /**
     * 是否菜单外链（否）
     */
    public static final int NO_FRAME = 0;

    /**
     * 菜单类型（目录）
     */
    public static final int TYPE_DIR = 1;

    /**
     * 菜单类型（菜单）
     */
    public static final int TYPE_MENU = 2;

    /**
     * 菜单类型（按钮）
     */
    public static final int TYPE_BUTTON = 3;

    /**
     * Layout组件标识
     */
    public static final String LAYOUT = "Layout";

    public static final String PARENT_VIEW = "ParentView";

    public static final String INNER_LINK = "InnerLink";

    /**
     * 校验返回结果码
     */
    public static final String UNIQUE = "0";
    public static final String NOT_UNIQUE = "1";


    /**
     * www主域
     */
    public static final String WWW = "www.";
    public static final String HTTP = "http://";
    public static final String HTTPS = "https://";

    public static final long MILLIS_SECOND = 1000;
    public static final long MILLIS_MINUTE = 60 * MILLIS_SECOND;


    public static final String EXPRESS_J_CODE = "J";

    public static final String EXPRESS_D_CODE = "D";

    public static final String EXPRESS_JD_CODE = EXPRESS_J_CODE + EXPRESS_D_CODE;

    public static final String EXPRESS_S_CODE = "S";

    public static final String EXPRESS_F_CODE = "F";

    public static final String EXPRESS_SF_CODE = EXPRESS_S_CODE + EXPRESS_F_CODE;

    public static final String EXPRESS_Y_CODE = "Y";

    public static final String EXPRESS_T_CODE = "T";

    public static final String EXPRESS_YT_CODE = EXPRESS_Y_CODE + EXPRESS_T_CODE;

    public static final String ES_LABEL_HITS = "hits";
    public static final String ES_LABEL_SOURCE = "_source";
    public static final String ES_LABEL_SCORE = "_score";
    public static final String SPLIT_TAG = ":";

    /*问题id和回答id前缀*/
    public static final String PREFIX_OF_QUESTION_ID = "Q";
    public static final String PREFIX_OF_ANSWER_ID = "A";
    public static final String PREFIX_OF_CONVERSATION_ID = "C";
    /**
     * 默认系统id
     */
    public static final String DEFAULT_SYSTEM_ID  = "chatbot-01";

    public static final String LINK_OF_TABLE = "link_of_table";


    /**
     * 消息中心systemId
     */
    public static final String MC_METRICS_SYSTEM_ID = "83";

    /**
     *
     *养猪工具公众号 需要关注后才能收到消息
     */
    public static final String PIG_HELPER_ACCOUNT_ID = "114";

    /**
     *预警消息次数限制
     */
    public static final String ALARM_MESSAGE_DAY_TIMES_LIMIT = ConfigService.getAppConfig().getProperty("alarm.message.day.tims.limit", null);
    /**
     * 环境
     */
    public static final String SPRING_PROFILES_ACTIVE = ConfigService.getAppConfig().getProperty("spring.profiles.active", null);
    /**
     * 默认猪场
     */
    public static final String DEFAULT_PIG_FARM_ID = ConfigService.getAppConfig().getProperty("default.pig.farm.id", null);
    /**
     * transfer.pig.farm.id = 2105111119200001077
     */
    public static final String TRANSFER_PIG_FARM_ID = ConfigService.getAppConfig().getProperty("transfer.pig.farm.id", null);


    public static final int CONTENT_TYPE_OF_QUESTION = 1;
    public static final int CONTENT_TYPE_OF_THOUGHT = 2;
    public static final int CONTENT_TYPE_OF_ANSWER = 3;


    /**
     * 项目名
     */
    public static final String PROJECT_NAME = RuntimeIdentity.outboundName();


    /**
     * 短信
     */
    public static final String MC_HOST = ConfigService.getAppConfig().getProperty("mc.host", null);
    public static final String MC_CERT_CODE = ConfigService.getAppConfig().getProperty("mc.certCode", null);
    public static final String ALARM_USER_PHONE_LIST = ConfigService.getAppConfig().getProperty("alarm.user.phone.list", null);

    /**
     * 环境
     */
    public static final String ENV = ConfigService.getAppConfig().getProperty("env", "dev");

    public static final String PROMPT_LOG_DOMAIN = ConfigService.getAppConfig().getProperty("prompt.log.domain", null);


    /**
     * 猪小慧
     */
    public static final String SMS_TITLE_ID = "EbuY8hDtAyaUemGQ";


    /**
     *功能首页关联类型 1
     */
    public static final int HOMEPAGE_FUNCTION_RELATION_TYPE = 1;


}
