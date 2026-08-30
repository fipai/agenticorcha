package com.nxin.chatbot.openplat.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.openplat.properties.OpenPlatProperties;
import com.nxin.chatbot.openplat.service.OpenPlatService;
import com.nxin.chatbot.openplat.vo.OpenPlatResult;
import com.nxin.common.constants.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

import java.util.concurrent.TimeUnit;

import static com.nxin.chatbot.common.constants.RedisConstants.OPEN_PLAT_TOKEN;

/**
 * 农信开放平台服务封装
 *
 * @author slj
 * @date 2023/06/06 15:30
 **/
@Service
public class OpenPlatServiceImpl implements OpenPlatService {

    private final Logger logger = LoggerFactory.getLogger(OpenPlatServiceImpl.class);


    @Resource
    private OpenPlatProperties openPlatProperties;

    @Resource
    private RedisCache redisCache;

    /**
     * 获取鉴权token
     *
     * url https://openplat.znt.com.cn /api/auth/token
     * 参数名称	必选	类型	描述
     * appId	是	string	应用唯一标识，应用审核通过后获得
     * appSecret	是	string	应用密钥，应用审核通过后获得
     * {"code":0,"data":{"token":"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJleHAiOjE2ODYyOTgxMzYsImtleSI6IjFsZ2p6ZXZhYTcwY3Q1NmNhNDMxaWI1MjAwb2dyc2VrIn0.tt_31jDe9PqN8oGvCpVT6QHUENC9QkuQoUYNqKXz-3Y","expire":1686298136},"message":"服务请求成功"}
     * @return 返回
     */
    @Override
    public String getAuthToken() {
        String token = redisCache.getCacheObject(OPEN_PLAT_TOKEN);
        if (null == token) {
            OpenPlatResult result = openPlatProperties.getAuthToken();
            logger.info("认证接口返回：{}",result);
            if (Constants.SUCCESS == result.getCode()) {
                JSONObject data = JSON.parseObject(result.getData().toString());
                token = data.getString("token");
                if (null != token) {
                    long expire = data.getLongValue("expire");
                    redisCache.setCacheObject(OPEN_PLAT_TOKEN, token, expire, TimeUnit.SECONDS);
                }
            }
        }
        return token;
    }

}
