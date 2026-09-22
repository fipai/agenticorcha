package com.fip.chatbot.llm.openclaw.service;

import com.alibaba.fastjson2.JSONObject;

public interface OpenClawCallbackService {

    void processCallback(JSONObject callback);
}
