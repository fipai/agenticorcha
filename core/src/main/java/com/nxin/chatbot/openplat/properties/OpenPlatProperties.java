package com.nxin.chatbot.openplat.properties;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.openplat.vo.OpenPlatResult;
import com.nxin.common.utils.HttpClientService;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.HashMap;

/**
 * 农信开放平台
 *
 * @author sunlingjun
 * @date 2023/06/06 17:18
 **/
@Component
@ConfigurationProperties(prefix = "openplat")
@Data
public class OpenPlatProperties {
    private Logger logger = LoggerFactory.getLogger(OpenPlatProperties.class);
    /**
     * host: https://openplat.t.znt.com.cn/
     */
    private String host;
    /**
     * 认证接口 api/auth/token
     */
    private String authTokenUrl;

    private String appId;
    private String appSecret;

    public static void main(String[] args) {

        OpenPlatProperties openPlatProperties = new OpenPlatProperties();
        openPlatProperties.setHost("https://openplat.t.znt.com.cn/");

    }

    /**
     * 1、获取开放平台认证接口
     *
     * @return 结果
     */
    public OpenPlatResult getAuthToken() {
        String url = host + authTokenUrl;
        long start = System.currentTimeMillis();
        HashMap<String, String> params = new HashMap<>(2);
        params.put("appId", appId);
        params.put("appSecret", appSecret);
        String response = HttpClientService.doPostJson(url, null, JSONObject.toJSONString(params));
        long end = System.currentTimeMillis();
        logger.info("请求农信开放平台-认证接口：耗时：【{}ms】，接口：【{}】", end - start, url);
        return JSON.parseObject(response).toJavaObject(OpenPlatResult.class);
    }


}
