package com.nxin.chatbot.aliyun.nls.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.alibaba.nls.client.AccessToken;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.aliyun.nls.service.AlibabaNLSService;
import com.nxin.common.entity.SysResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.util.Strings;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.HashMap;

@Slf4j
@Service
public class AlibabaNLSServiceImpl implements AlibabaNLSService {

    public static final String ALIBABA_NLS_ACCESS_KEY = ConfigService.getAppConfig().getProperty("alibabaNLSAccessKeys", null);
    public static final HashMap<String, String> ACCESS_KEY_MAP = buildMap();

    private static HashMap<String, String> buildMap() {
        //        log.info("BASE_PHOTO_URL={}", ALIBABA_NLS_ACCESS_KEY);
        String[] list = Strings.splitList(AlibabaNLSServiceImpl.ALIBABA_NLS_ACCESS_KEY);
        HashMap<String, String> map= new HashMap<>();
        for (String s : list) {
            log.info("s={}", s);
            String[] kv = s.split(":");
            if (kv.length == 2) {
                String key = kv[0];
                String value = kv[1];
                map.put(key, value);
            }
        }
        return map;
    }


    /**
     * alibaba nls token获取
     *
     * @param accessKeyId accessKeyId
     * @return token
     */
    @Override
    public SysResult<?> getToken(String accessKeyId) {
        if (!ACCESS_KEY_MAP.containsKey(accessKeyId)) {
            return SysResult.fail("accessKeyId不存在");
        }
        //***REMOVED_ALIBABA_KEY***:***REMOVED_ALIBABA_SECRET***
//        String accessKeyId = "***REMOVED_ALIBABA_KEY***";
//        String accessKeySecret = "***REMOVED_ALIBABA_SECRET***";
//        log.info("accessKeyId="+accessKeyId+"; accessKeySecret="+accessKeySecret);
        AccessToken accessToken = new AccessToken(accessKeyId, ACCESS_KEY_MAP.get(accessKeyId));
        JSONObject res = null;
        try {
            accessToken.apply();
            res = new JSONObject(2);
            res.put("token",accessToken.getToken());
            res.put("expireTime",accessToken.getExpireTime());
            log.info("Token: " + accessToken.getToken() + ", expire time: " + accessToken.getExpireTime());
        } catch (IOException e) {
            log.error("token general exception! {} params appId = {}",e.getMessage(), accessKeyId);
        }
        if (null == res) {
            return SysResult.fail("token获取失败");
        }
        return SysResult.success(res);
    }
}
