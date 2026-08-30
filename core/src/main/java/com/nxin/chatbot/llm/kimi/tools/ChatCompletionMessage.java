package com.nxin.chatbot.llm.kimi.tools;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
public class ChatCompletionMessage implements Serializable {
    @Serial
    private static final long serialVersionUID = -6544171223679233390L;
    public String role;
    public String name;
    public String content;
    public Boolean partial;

    public ChatCompletionMessage() {

    }

    public ChatCompletionMessage(String role, String content) {
        this.role = role;
        this.content = content;
    }

    public ChatCompletionMessage(String role, String name, String content, Boolean partial) {
        this.role = role;
        this.name = name;
        this.content = content;
        this.partial = partial;
    }

}
