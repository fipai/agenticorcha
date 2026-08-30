package com.nxin.chatbot.llm.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 会话内容参数 UserChats
 *
 * @author slj
 * @date 2023/08/25 11:06
 **/
@Data
public class UserChats implements Serializable {

    @Serial
    private static final long serialVersionUID = -4749850143645421889L;

    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";
    public static final String ROLE_SYSTEM = "system";

    /**
     * 两种：
     * 通道一：用户-user 模型回复-assistant [{"role": "user", "content": "你叫什么名字"}, {"role": "assistant", "content": "我叫NXIN"}, {"role": "user", "content": "哦好的。"}]
     * 通道二：用户-user 模型回复-system  [{"role": "system", "content": "Say hello when you answer"}, {"role": "user", "content": "美猴王的生平"}]
     */
    private String role;
    private String content;


    public UserChats(String role, String content) {
        this.role = role;
        this.content = content;
    }

    public static String getRoleType(int type) {
        if (1 == type) {
            return ROLE_ASSISTANT;
        } else if (2 == type) {
            return ROLE_SYSTEM;
        } else {
            return ROLE_USER;
        }
    }
}
