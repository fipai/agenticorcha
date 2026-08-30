package com.nxin.chatbot.llm.kimi.tools;

public enum ChatMessageRole {
    SYSTEM, USER, ASSISTANT;

    public String value() {
        return this.name().toLowerCase();
    }
}
