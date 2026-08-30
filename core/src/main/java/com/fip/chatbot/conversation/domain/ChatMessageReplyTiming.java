package com.nxin.chatbot.conversation.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 问答请求耗时 sidecar
 * chat_message_reply_timing
 */
@Data
public class ChatMessageReplyTiming implements Serializable {

    private Long id;
    private String questionId;
    private String conversationId;
    private Long userId;
    private String humanCode;
    private Integer systemId;
    private Integer roleType;
    private String entryPoint;
    private String messageChannel;
    private String channelName;
    private String channelSource;
    private String channelImpl;
    private Long resolvedBotId;
    private String sseChannel;
    private String firstEvent;
    private String endEvent;
    private Long controllerEntryMs;
    private Long channelStartMs;
    private Long firstResponseMs;
    private Long finishMs;
    private Integer preChannelMs;
    private Integer firstWaitMs;
    private Integer lastWaitMs;
    private Integer firstWaitTotalMs;
    private Integer totalMs;
    /** 0进行中 1成功 2无首包 3超时 4异常 */
    private Integer timingStatus;
    private Boolean status;
    private Date createTime;
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
