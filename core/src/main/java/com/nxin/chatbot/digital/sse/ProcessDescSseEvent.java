package com.nxin.chatbot.digital.sse;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 技能 process_desc 生成结果 SSE 跨实例分发消息体。
 */
@Data
public class ProcessDescSseEvent implements Serializable {

    @Serial
    private static final long serialVersionUID = 1749021600001L;

    private Long functionId;

    /** SSE 事件名，如 result */
    private String eventName;

    /** SSE data 段 JSON 字符串 */
    private String data;
}
