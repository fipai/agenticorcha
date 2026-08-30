package com.nxin.chatbot.llm.kimi.tools;

import com.google.gson.annotations.SerializedName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
public class KimiFile implements Serializable {
    @Serial
    private static final long serialVersionUID = -6961330394555783052L;
    private String id;
    private String object;
    private Integer bytes;
    @SerializedName("created_at")
    private Long createdAt;
    private String filename;
    private String purpose;
    private String status;
    @SerializedName("status_details")
    private String statusDetails;
}
