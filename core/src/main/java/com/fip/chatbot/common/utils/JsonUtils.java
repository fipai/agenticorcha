package com.nxin.chatbot.common.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;

/**
 * @Description: json 相关工具类
 * @Author: wenyongyuan
 * @Date: 2023/12/19
 **/
@Slf4j
public class JsonUtils {

    /**
     * 判断字符串是否是jsonObject类型
     *
     * @param str
     * @return
     */
    public static Boolean isJsonObject(String str) {
        try {
            Object parse = JSON.parse(str);
            if (parse instanceof JSONObject) {
                return true;
            } else if (parse instanceof JSONArray) {
                return false;
            } else {
                log.error("无法的判断字符串是否是jsonObject, str :{}", str);
                return null;
            }
        } catch (RuntimeException e) {
            log.error("判断字符串是否是jsonObject异常,str:{}", str, e);
            return null;
        }
    }
}
