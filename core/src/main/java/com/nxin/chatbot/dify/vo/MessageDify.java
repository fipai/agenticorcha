package com.nxin.chatbot.dify.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * dify 消息实体
 * 2024-05-09 slj
 * {
 *     "inputs": {},
 *     "query": "查询广东省生猪价格?",
 *     "response_mode": "streaming",
 *     "conversation_id": "",
 *     "user": "abc-123",
 *     "files":  [
 *       {
 *         "type": "image",
 *         "transfer_method": "remote_url"
 *         "url": "https://cloud.dify.ai/logo/logo-site.png"
 *       }
 *     ]
 * }
 */
@Data
public class MessageDify {

    private HashMap<String, Object> inputs = new HashMap<>(6);;
    private String query;
    private String response_mode;
    private String conversation_id;
    private String user;
    private ArrayList<File> files;


}
