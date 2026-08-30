package com.nxin.chatbot.llm.kimi.tools;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

@Data
public class ModelsList implements Serializable {
    @Serial
    private static final long serialVersionUID = 7489410608516259131L;
    private List<Model> data;
    public ModelsList() {
    }
    public ModelsList(List<Model> data) {
        this.data = data;
    }
}
