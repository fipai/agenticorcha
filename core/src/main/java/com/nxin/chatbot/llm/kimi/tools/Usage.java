package com.nxin.chatbot.llm.kimi.tools;

import com.google.gson.annotations.SerializedName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
public class Usage implements Serializable {
    @Serial
    private static final long serialVersionUID = 558769281775559254L;
    @SerializedName("prompt_tokens")
    private Integer promptTokens;
    @SerializedName("completion_tokens")
    private Integer completionTokens;
    @SerializedName("total_tokens")
    private Integer totalTokens;
}
