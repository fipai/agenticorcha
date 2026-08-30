package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.common.constants.Constants;
import com.nxin.common.utils.OkHttpClientManager;
import com.nxin.chatbot.common.utils.StringUtils;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 用户中心-移动端
 *
 * @author slj
 * @date 2022/07/20 11:29
 **/
@Component
@ConfigurationProperties(prefix = "m")
@Data
public class MucProperties {
    private String host;
    private String userIdByToken;

    /**
     * 小程序端：通过登录后返回token获取用户中心登录用户id
     *
     * @param token token 参数
     * @return 用户id
     * @throws Exception 异常
     */
    public String getUserByToken(String token) throws Exception {
        Map<String, String> headParam = new HashMap<>(1);
        headParam.put("Content-Type", "application/x-www-form-urlencoded");
        Map<String, String> params = new HashMap<>();
        params.put("token", token);

        String resultStr = OkHttpClientManager.postRequest(host + userIdByToken, params, headParam, 5000);
        if (StringUtils.isNotEmpty(resultStr)) {
            JSONObject result = JSON.parseObject(resultStr);
            if (result.getString(Constants.CODE).equals(Constants.ZERO_STR)) {
                return result.getString(Constants.DATA);
            }
        }
        return "";
    }

}
