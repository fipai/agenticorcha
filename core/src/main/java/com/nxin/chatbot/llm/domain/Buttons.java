package com.nxin.chatbot.llm.domain;

/**
 * 按钮
 *
 * @author slj
 * @date 2023/08/25 10:37
 **/
public class Buttons {
    private String title;
    private String payload;
    public void setTitle(String title) {
        this.title = title;
    }
    public String getTitle() {
        return title;
    }

    public void setPayload(String payload) {
        this.payload = payload;
    }
    public String getPayload() {
        return payload;
    }
}
