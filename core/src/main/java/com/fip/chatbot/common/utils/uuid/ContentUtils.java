package com.nxin.chatbot.common.utils.uuid;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;

/**
 * @Description: 文本工具类
 * @Author: wenyongyuan
 * @Date: 2023/7/5
 **/
@Slf4j
public class ContentUtils {
    public static final char[] HEX_DIGITS = {'0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'};

    /**
     * 敏感词校验
     * true 表示通过 false 表示不通过
     * 如果发生异常 默认通过
     *
     * @param content
     * @return
     * @throws Exception
     */
    public static JSONObject reqContentCensor(String content) {
        if (StringUtils.isBlank(content)) {
            return new JSONObject();
        }
        Map<String, String> paramMap = new HashMap<>();
        paramMap.put("content", content);
        return postAiCensor("/ai/textCensor", paramMap, "contentCensor");
    }

    /**
     * 图像内容审核（与 textCensor 返回结构一致）
     *
     * @param imagePath  图片完整 URL
     * @param strategyId 策略 Id，非必填
     */
    public static JSONObject reqImageCensor(String imagePath, Integer strategyId) {
        if (StringUtils.isBlank(imagePath)) {
            return new JSONObject();
        }
        Map<String, String> paramMap = new HashMap<>();
        paramMap.put("imagePath", imagePath);
        if (strategyId != null) {
            paramMap.put("strategyId", strategyId.toString());
        }
        return postAiCensor("/ai/imgCensor", paramMap, "imgCensor");
    }

    private static JSONObject postAiCensor(String path, Map<String, String> businessParams, String logTag) {
        JSONObject resultObj = new JSONObject();
        try {
            Long timestamp = System.currentTimeMillis();
            Map<String, String> paramMap = new HashMap<>(businessParams);
            paramMap.put("timestamp", timestamp.toString());
            paramMap.put("systemId", "14");
            paramMap.put("accessToken", getToken(ConstantConfig.USERCENTER_KEY, timestamp));
            String url = ConstantConfig.BASIC_SERVICE_DOMAIN + path;
            String result = HttpClientService.doPostForm(url, new HashMap<>(), paramMap, StandardCharsets.UTF_8,
                ConstantsSystem.CONTENT_CENSOR_HTTP_TIMEOUT_SECONDS);
            return JSONObject.parseObject(result);
        } catch (Exception e) {
            log.error("{}() error", logTag, e);
            return resultObj;
        }
    }

    public static String getToken(String key, Long timeStamp) throws NoSuchAlgorithmException {
        String text = key + timeStamp.toString();
        MessageDigest messageDigest = MessageDigest.getInstance("MD5");
        if (org.springframework.util.StringUtils.hasText("UTF-8")) {
            messageDigest.update(text.getBytes(StandardCharsets.UTF_8));
        } else {
            messageDigest.update(text.getBytes());
        }
        final byte[] digest = messageDigest.digest();
        return getFormattedText(digest);
    }

    private static String getFormattedText(final byte[] bytes) {
        final StringBuilder buf = new StringBuilder(bytes.length * 2);
        for (byte aByte : bytes) {
            buf.append(HEX_DIGITS[(aByte >> 4) & 0x0f]);
            buf.append(HEX_DIGITS[aByte & 0x0f]);
        }
        return buf.toString();
    }

}
