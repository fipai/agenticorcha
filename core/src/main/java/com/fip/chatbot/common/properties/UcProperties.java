package com.nxin.chatbot.common.properties;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.common.utils.HttpClientService;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.HashMap;
import java.util.HashSet;

import static com.nxin.chatbot.common.utils.BasicServiceUtil.UC_SYSTEM_ID;

@Component
@ConfigurationProperties(prefix = "uc")
@Data
@Slf4j
public class UcProperties {
    private String url;


    /**
     * 批量获取用户信息
     *
     * @return
     */
    public JSONArray reqBatchGetUserInfo(HashSet<String> boIdSet) {
        String reqUrl = url + "person/getUserByIdList";
        if (CollectionUtils.isEmpty(boIdSet)){
            return null;
        }
        HashMap<String, String> param = new HashMap<>();
        String boIds = String.join(",", boIdSet);
        param.put("ids", boIds);
        HashMap<String, String> headerMap = new HashMap<>();
        headerMap.put("systemId", UC_SYSTEM_ID);
        String s = HttpClientService.doPostForm(reqUrl, headerMap, param);
        JSONObject result = JSONObject.parse(s);
        Integer code = result.getInteger("code");
        if (code!=0){
            log.error("用户中心批量查询用户信息异常，boIds：【{}】", boIds);
            return null;
        }
       return result.getJSONArray("data");
    }

}
