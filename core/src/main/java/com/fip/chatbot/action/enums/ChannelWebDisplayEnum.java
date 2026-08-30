package com.nxin.chatbot.action.enums;

import lombok.Getter;
import lombok.ToString;

/**
 * @Description: 通道前端显示映射枚举
 * 消息通道 0:解答型 1:分析型 2:规则型 3:Dify 4:Kimi 5:Report 6:猪小慧2.0
 * @Author: wenyongyuan
 * @Date: 2024/9/13
 **/
@Getter
@ToString
public enum ChannelWebDisplayEnum {

    EXPLAIN(0,"解答型"),
    ANALYSE(1,"分析型--猪小慧1.0"),
    RULE(2,"规则型"),
    DIFY(3,"dify"),
    KIMI(4,"KIMI"),
    REPORT(5,"Report"),
    PIG2(6,"猪小慧2.0");


    private final Integer channelIndex;
    private final String  channelDescription;

    ChannelWebDisplayEnum(Integer channelIndex, String channelDescription) {
        this.channelIndex = channelIndex;
        this.channelDescription = channelDescription;
    }
}
