package com.nxin.chatbot.common.utils;

/**
 * @author ljj
 * @create 2020/9/30 15:15
 */
public class ZntUtils {

    private static String androidAgentPre = "com.dbn.OAConnect";

    private static String iosAgentPre = "OAConnect/";

    private static String OAConnectStore = "OAConnectStore/";

    /**
     * 是否 在智农通打开h5
     *
     * @param userAgent
     * @return
     */
    public static Boolean isInZnt(String userAgent) {
        Boolean isZnt = false;
        if (userAgent != null && !"".equals(userAgent)
                && (userAgent.startsWith(androidAgentPre)
                || userAgent.startsWith(iosAgentPre)
                || userAgent.startsWith(OAConnectStore))) {
            isZnt = true;
        }
        return isZnt;
    }
}
