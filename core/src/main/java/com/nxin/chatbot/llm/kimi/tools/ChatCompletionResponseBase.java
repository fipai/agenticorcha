package com.nxin.chatbot.llm.kimi.tools;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
public class ChatCompletionResponseBase implements Serializable {
    @Serial
    private static final long serialVersionUID = 2566621086926884495L;
    private String id = "-1";
    private String object;
    private long created;
    private String model;

}
