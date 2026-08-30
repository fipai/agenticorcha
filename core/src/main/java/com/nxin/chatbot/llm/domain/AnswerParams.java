package com.nxin.chatbot.llm.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 解答型接口参数对象
 *
 * @author slj
 * @date 2023/08/25 11:15
 **/
public class AnswerParams implements Serializable {
    @Serial
    private static final long serialVersionUID = -4848973959380559453L;

    private String model;
    private List<UserChats> messages;
    private String temperature;
    private String max_length;
    public void setModel(String model) {
        this.model = model;
    }
    public String getModel() {
        return model;
    }

    public void setMessages(List<UserChats> messages) {
        this.messages = messages;
    }
    public List<UserChats> getMessages() {
        return messages;
    }

    public void setTemperature(String temperature) {
        this.temperature = temperature;
    }
    public String getTemperature() {
        return temperature;
    }

    public void setMax_length(String max_length) {
        this.max_length = max_length;
    }
    public String getMax_length() {
        return max_length;
    }

    @Override
    public String toString() {
        return "AnswerParams{" +
                "model='" + model + '\'' +
                ", temperature='" + temperature + '\'' +
                ", max_length='" + max_length + '\'' +
                '}';
    }
}
