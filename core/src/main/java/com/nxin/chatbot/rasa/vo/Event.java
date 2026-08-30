package com.nxin.chatbot.rasa.vo;

import java.util.HashMap;

/**
 * Rasa Event
 *
 * @author slj
 * @date 2023/06/27 11:16
 **/
public class Event {

    /**
     * event : user  slot
     */
    String event;

    /**
     * 时间戳
     */
    long timestamp = System.currentTimeMillis();

    /**
     * 元数据：不参与rasa 对话运算
     * metadata字段的内容对Rasa来说是透明的，Rasa会将这些数据传递到相关的响应消息中，但不会直接使用它们来进行对话管理或决策。
     */
    HashMap<String, Object> metadata;

    String name;

    String value;
}
