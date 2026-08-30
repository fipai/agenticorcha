package com.nxin.chatbot.common.utils;

import java.util.HashMap;
import java.util.Map;

/**
 * 外部接口访问工具类
 *
 * @author bixuebo
 * @date 2018年2月9日
 * @description
 */
public class RemoteServiceUtils {

    /**
     * @param certCode certCode
     * @param systemId systemId
     * @return Map<String, Object>
     * @throws
     * @Title getAccessTokenStr
     * @Description 封装请求参数
     */
    public static Map<String, Object> getAccessTokenStr(String certCode, String systemId) {
        Map<String, Object> result = new HashMap<>();
        String timestamp = System.currentTimeMillis() + "";
        String accessToken = EncryptCodeUtil.PARSE32(certCode + timestamp);
        result.put("systemId", systemId);
        result.put("timestamp", timestamp);
        result.put("accessToken", accessToken);
        return result;
    }

}
