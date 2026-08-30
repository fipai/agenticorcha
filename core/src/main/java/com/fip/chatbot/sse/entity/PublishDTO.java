package com.nxin.chatbot.sse.entity;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 推送消息
 *
 * @author slj
 * @date 2022/09/26 16:21
 **/
@Data
public class PublishDTO implements Serializable {
    @Serial
    private static final long serialVersionUID = -8767337837378096502L;
    private String title;
    private ChatChannelEvent content;
    /**
     * 发送范围：个人、工作室、全站
     */
    private Scope scope;
    /**
     * 发送目标：
     * 个人：用户id
     * 工作室：工作室id
     * 全站：null
     */
    private String target;

}
