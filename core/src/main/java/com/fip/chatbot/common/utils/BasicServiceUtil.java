package com.nxin.chatbot.common.utils;


import com.ctrip.framework.apollo.ConfigService;

import lombok.extern.slf4j.Slf4j;


import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;


@Slf4j
public class BasicServiceUtil {
    /**
     * http://basicservice.t.nxin.com/
     */
    private static final String BASIC_SERVICE_URL = ConfigService.getAppConfig().getProperty("uc.service.url", "http://basicservice.t.nxin.com/");
    /**
     * systemId
     */
    public static final String UC_SYSTEM_ID = ConfigService.getAppConfig().getProperty("cas.systemId", "79");
    /**
     * key
     */
    public static final String MEETING_SYSTEM_KEY = ConfigService.getAppConfig().getProperty("usercenter.key", "Rewf44");


    public static String getToken(String key, Long timeStamp) throws NoSuchAlgorithmException {
        // 12 pIlzjt  29 sGr1Q9
        String text = key + timeStamp.toString();
        MessageDigest messageDigest = MessageDigest.getInstance("MD5");
        if (org.springframework.util.StringUtils.hasText(StandardCharsets.UTF_8.toString())) {
            messageDigest.update(text.getBytes(StandardCharsets.UTF_8));
        }
        else {
            messageDigest.update(text.getBytes());
        }
        final byte[] digest = messageDigest.digest();
        return MD5.getFormattedText(digest);
    }
}
