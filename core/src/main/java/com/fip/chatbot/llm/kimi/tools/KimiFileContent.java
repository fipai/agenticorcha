package com.nxin.chatbot.llm.kimi.tools;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
public class KimiFileContent implements Serializable {
    @Serial
    private static final long serialVersionUID = -5732028633453786787L;
    private String content;
    private String file_type;
    private String filename;
    private String title;
    private String type;
}
