package com.nxin.common.utils;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.MD5;
import com.nxin.common.constants.Constants;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Objects;

/**
 * @Classname McUtils
 * @Description 消息预警工具类
 * @Date 2022/9/5 10:54
 * @Author WenYongYuan
 */
@Slf4j
public class McAlarmUtils {


    public static void sendAlarmOfSmsAndWeChat(String content, String userPhoneList, String hostName) {
        try {
            if (StringUtils.isBlank(content) || StringUtils.isBlank(userPhoneList)) {
                return;
            }
            long timeMillis = System.currentTimeMillis();
            JSONObject jsonObject = new JSONObject();
            jsonObject.put("message", content);
            jsonObject.put("pQueueChannel", "general");
            jsonObject.put("messageSendDescribe", "WeChat,SMS");
            jsonObject.put("phoneNumber", userPhoneList);
            jsonObject.put("hostName", hostName);
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            jsonObject.put("dateTime", LocalDateTime.now().format(formatter));
            HashMap<String, String> headerMap = getHeaderMap(timeMillis, Constants.MC_METRICS_SYSTEM_ID, Constants.MC_CERT_CODE);
            String mcSendSMSUrl = Constants.MC_HOST + "/message/sendAlarm?businessChannel=SELECTED_CHANNEL_3&systemId="+Constants.MC_METRICS_SYSTEM_ID;
            String s = HttpClientService.doPostJson(mcSendSMSUrl, headerMap, jsonObject.toString());
            log.info("发送短信预警返回结果：【{}】", s);
        } catch (RuntimeException e) {
            log.error("发送短信预警异常，error:【{}】", e.getMessage());
        }
    }

    /**
     * 获取accessToken
     *
     * @param certCode
     * @param timestamp
     * @return
     */
    private static String getAccessToken(String certCode, long timestamp) {
        return Objects.requireNonNull(MD5.encryption(certCode + timestamp)).toLowerCase(Locale.ROOT);
    }


    /**
     * 获取headerMap
     *
     * @param timeMillis
     * @param systemId
     * @param certCode
     * @return
     */
    private static HashMap<String, String> getHeaderMap(long timeMillis, String systemId, String certCode) {
        HashMap<String, String> headerMap = new HashMap<>(16);
        headerMap.put("timestamp", timeMillis + "");
        headerMap.put("systemId", systemId);
        headerMap.put("accessToken", getAccessToken(certCode, timeMillis));
        return headerMap;
    }
}
