package com.nxin.chatbot.common.utils;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.constants.ConstantConfig;
import com.nxin.common.utils.HttpClientService;
import lombok.extern.slf4j.Slf4j;

import java.security.NoSuchAlgorithmException;

@Slf4j
public class CmsUtils {


    /**
     * 通过文章id或者文章详情
     *
     * @param id
     * @return
     * @throws NoSuchAlgorithmException
     */
    public static JSONObject getInfoByPostId(String id) {
        String url = ConstantConfig.GATEWAY_URL + "api/nxin.information.content.get/1.0?id=" + id;
        String s = HttpClientService.doGet(url, null, 10);
        return JSONObject.parseObject(s);
    }

    /**
     * 通过文章id或者文章详情
     *
     * @param id
     * @return
     * @throws NoSuchAlgorithmException
     */
    public static JSONObject getInfoByPostId(String url, String id) {
        url = url + "?id=" + id;
        String s = HttpClientService.doGet(url, null, 10);
        log.info("请求地址：【{}】,返回的结果：【{}】", url, s);
        return JSONObject.parseObject(s);
    }
}
