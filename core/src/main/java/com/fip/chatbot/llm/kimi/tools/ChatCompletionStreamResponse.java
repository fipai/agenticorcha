package com.nxin.chatbot.llm.kimi.tools;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
@EqualsAndHashCode(callSuper = true)
@Data
public class ChatCompletionStreamResponse extends ChatCompletionResponseBase implements Serializable {
    @Serial
    private static final long serialVersionUID = -4201705047652936980L;
    private List<ChatCompletionStreamChoice> choices;
}