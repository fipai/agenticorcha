package com.nxin.chatbot.llm.kimi.tools;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
@EqualsAndHashCode(callSuper = true)
@Data
public class ChatCompletionResponse extends ChatCompletionResponseBase implements Serializable {
    @Serial
    private static final long serialVersionUID = 2566621086926884495L;
    private List<ChatCompletionChoice> choices;
    private Usage usage;
    public List<ChatCompletionChoice> getChoices() {
        if (choices == null) {
            return List.of();
        }
        return choices;
    }
}
