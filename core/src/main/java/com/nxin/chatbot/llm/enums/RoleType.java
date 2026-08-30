package com.nxin.chatbot.llm.enums;

import lombok.Getter;

/**
 * 定义：
 * 角色类型/通道类型
 *
 * @author slj
 * @date 2023/08/25 09:52
 */
@Getter
public enum RoleType {
    ANSWER("0", "解答型-大模型"),
    ANALYTIC("1", "猪小慧1.0"),
    RASA("2", "rasa"),
    DIFY("3","dify"),
    KIMI("4","kimi"),
    REPORT("5","report"),
    ZXH2("6","猪小慧2.0"),
    DOUBAO("7","豆包"),
    OPENCLAW("8","openclaw"),
    CLAWAGENT("9","clawagent"),
    FAST_CHANNEL("10","快速通道");


    private final String id;
    private final String name;

    RoleType(String id, String name) {
        this.id = id;
        this.name = name;
    }

}

