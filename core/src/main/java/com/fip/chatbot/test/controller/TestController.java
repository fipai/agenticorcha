package com.nxin.chatbot.test.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.elasticsearch.ElasticSearchUtil;
import com.nxin.common.entity.SysResult;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "chatbot.debug.test-controller.enabled", havingValue = "true", matchIfMissing = false)
@RequestMapping("/api/portal/v1/test/")
public class TestController {

    public static final JSONObject CHANNEL_DEFAULT = ElasticSearchUtil.getInstance().GetRequestFormats("json/test.json");
    @GetMapping("test/user/get")
    public SysResult<?> getTestUser() {
        return SysResult.success(CHANNEL_DEFAULT);
    }
}
