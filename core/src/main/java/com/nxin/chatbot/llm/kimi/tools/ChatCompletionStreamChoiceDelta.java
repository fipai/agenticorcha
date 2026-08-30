package com.nxin.chatbot.llm.kimi.tools;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
public class ChatCompletionStreamChoiceDelta implements Serializable {
    @Serial
    private static final long serialVersionUID = -966851577763358538L;
    private String content;
    private String role;

    public String getContent() {
        return content;
    }

    public String getRole() {
        return role;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public ChatCompletionStreamChoiceDelta(String content, String role) {
        this.content = content;
        this.role = role;
    }
}
