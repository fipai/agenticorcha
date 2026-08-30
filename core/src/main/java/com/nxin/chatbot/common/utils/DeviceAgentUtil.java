package com.nxin.chatbot.common.utils;

/**
 * @author sunlingjun
 * @date 2022-06-30
 */
public class DeviceAgentUtil {

    /**
     * 定义移动端请求的所有可能类型
     */
    private static final String[] AGENT = {"Android", "iPhone", "iPod", "iPad", "Windows Phone", "MQQBrowser"};

    /**
     * 判断User-Agent 是不是来自于手机
     *
     * @param ua ua
     * @return 是或否
     */
    public static boolean checkAgentIsMobile(String ua) {
        boolean flag = false;
        if (!ua.contains("Windows NT") || (ua.contains("Windows NT") && ua.contains("compatible; MSIE 9.0;"))) {
            // 排除 苹果桌面系统
            if (!ua.contains("Windows NT") && !ua.contains("Macintosh")) {
                for (String item : AGENT) {
                    if (ua.contains(item)) {
                        flag = true;
                        break;
                    }
                }
            }
        }
        return flag;

    }
}
