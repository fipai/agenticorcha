package com.nxin.chatbot.llm.enums;

import lombok.Getter;

@Getter
public enum ResponseMode {
    STREAMING("streaming", "流式"),
    BLOCKING("blocking", "阻塞式"),
    STREAMING_CALL_BACK("streaming_call_back", "流式回调"),
    COMPLETE_CALL_BACK("complete_call_back", "整体回调");

    private final String code;
    private final String name;

    ResponseMode(String code, String name) {
        this.code = code;
        this.name = name;
    }

}
