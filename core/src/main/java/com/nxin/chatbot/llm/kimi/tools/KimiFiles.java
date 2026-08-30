package com.nxin.chatbot.llm.kimi.tools;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
@Data
public class KimiFiles implements Serializable {
    @Serial
    private static final long serialVersionUID = 8648204155773603260L;
    private String object;
    private List<KimiFile> data;
}
