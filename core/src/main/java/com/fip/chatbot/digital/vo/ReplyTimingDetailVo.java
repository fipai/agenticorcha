package com.nxin.chatbot.digital.vo;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

@Data
public class ReplyTimingDetailVo implements Serializable {

    private String questionId;
    private String conversationId;
    private Long userId;
    private String humanCode;
    private Integer systemId;
    private String entryPoint;
    private String messageChannel;
    private String channelName;
    private String channelSource;
    private String channelImpl;
    private String sseChannel;
    private String firstEvent;
    private String endEvent;
    private Integer preChannelMs;
    private Integer firstWaitMs;
    private Integer lastWaitMs;
    private Integer firstWaitTotalMs;
    private Integer totalMs;
    private Integer timingStatus;
    private Date createTime;
}
