package com.nxin.chatbot.llm.kimi.tools;

import com.google.gson.annotations.SerializedName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
@Data
public class ChatCompletionRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 997468436205162580L;
    public String model;
    public List<ChatCompletionMessage> messages;

    @SerializedName("max_tokens")
    public Integer maxTokens;

    @SerializedName("temperature")
    public Float temperature;
    public Float topP;

    public Integer n;
    public Boolean stream;
    public List<String> stop;

    @SerializedName("presence_penalty")
    public Float presencePenalty;

    @SerializedName("frequency_penalty")
    public Float frequencyPenalty;

    public String user;

    public ChatCompletionRequest() {
    }

    public ChatCompletionRequest(String model, List<ChatCompletionMessage> messages, Integer maxTokens, Float temperature, Integer n) {
        this.model = model;
        this.messages = messages;
        this.maxTokens = maxTokens;
        this.temperature = temperature;
        this.n = n;
    }
}
