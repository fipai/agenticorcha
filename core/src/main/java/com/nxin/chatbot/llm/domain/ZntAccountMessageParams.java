package com.nxin.chatbot.llm.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;

/**
 * @Description: 智农通公众号消息
 * @Author: wenyongyuan
 * @Date: 2024/04/24 18:20:01
 **/
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class ZntAccountMessageParams extends MessageParams implements Serializable {

    @Serial
    private static final long serialVersionUID = -1703587063000L;

    /**
     * 接收者Id
     */
    private String receiverUserId;


}
