package com.nxin.chatbot.llm.kimi.tools;

import com.google.gson.annotations.SerializedName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
@Data
public class ChatCompletionChoice implements Serializable {
    @Serial
    private static final long serialVersionUID = -174714733489310271L;
    private int index;
    private ChatCompletionMessage message;

    @SerializedName("finish_reason")
    private String finishReason;

    public ChatCompletionChoice () {

    }
    public ChatCompletionChoice (int index, ChatCompletionMessage message, String finishReason) {
        this.index = index;
        this.message = message;
        this.finishReason = finishReason;

    }
}
