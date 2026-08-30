package com.nxin.chatbot.common.utils.uuid;

import com.nxin.chatbot.common.utils.DateTimeUtils;

/**
 * ID生成器工具类
 *
 * @author sunlingjun
 */
public class IdUtils {
    /**
     * 获取随机UUID
     *
     * @return 随机UUID
     */
    public static String randomUUID() {
        return UUID.randomUUID().toString();
    }

    /**
     * 简化的UUID，去掉了横线
     *
     * @return 简化的UUID，去掉了横线
     */
    public static String simpleUUID() {
        return UUID.randomUUID().toString(true);
    }

    /**
     * 获取随机UUID，使用性能更好的ThreadLocalRandom生成UUID
     *
     * @return 随机UUID
     */
    public static String fastUUID() {
        return UUID.fastUUID().toString();
    }

    /**
     * 简化的UUID，去掉了横线，使用性能更好的ThreadLocalRandom生成UUID
     *
     * @return 简化的UUID，去掉了横线
     */
    public static String fastSimpleUUID() {
        return UUID.fastUUID().toString(true);
    }

    /**
     * code 生成 prefix + 年月日时分 + 尾缀
     *
     * @param prefix 前缀
     * @param suffix 尾缀
     * @return code字符串
     */
    public static String randomCode(String prefix, String suffix) {
        StringBuffer sb = new StringBuffer(prefix);
        sb.append(DateTimeUtils.currentDateFormat(DateTimeUtils.DATE_TIME_FORMAT));
        sb.append(suffix);
        return sb.toString();
    }
}
