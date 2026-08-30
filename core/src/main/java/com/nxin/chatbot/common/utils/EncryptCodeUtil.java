package com.nxin.chatbot.common.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 加密类
 * Created by Administrator on 2016/3/16.
 */
public class EncryptCodeUtil {
    private static final Logger logger = LoggerFactory.getLogger(EncryptCodeUtil.class);

    private static MessageDigest MD5;

    static {
        try {
            MD5 = MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            logger.error("初始化 MD5 MessageDigest 失败", e);
        }
    }

    /**
     * 32位小写MD5
     */
    public static String PARSE32(String str) {
        String reStr;
        byte[] bytes = MD5.digest(str.getBytes());
        StringBuilder stringBuilder = new StringBuilder();
        for (byte b : bytes) {
            int bt = b & 0xff;
            if (bt < 16) {
                stringBuilder.append(0);
            }
            stringBuilder.append(Integer.toHexString(bt));
        }
        reStr = stringBuilder.toString();
        return reStr;
    }
}
