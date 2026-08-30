package com.nxin.chatbot.llm;

import com.nxin.chatbot.bot.domain.BotChannel;
import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import com.nxin.chatbot.llm.service.LLMChannel;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
public class LLMChannelAndData implements Serializable {
    @Serial
    private static final long serialVersionUID = -4162285956088811901L;
    //模型通道
    private LLMChannel channel;
    //模型通道数据
    private BotChannel botChannel;
    //当前的数字人、@的数智人
    private DigitalHuman digitalHuman;

    // 功能绑定的技能信息
    private FunctionSkillMetaInfo functionSkillMetaInfo;
    /**
     * 返回信息
     */
    private String text;

    public LLMChannelAndData() {
    }

    public LLMChannelAndData(LLMChannel channel, BotChannel botChannel, DigitalHuman digitalHuman) {
        this.channel = channel;
        this.botChannel = botChannel;
        this.digitalHuman = digitalHuman;
    }

    public LLMChannelAndData(LLMChannel channel, BotChannel botChannel, DigitalHuman digitalHuman, FunctionSkillMetaInfo functionSkillMetaInfo) {
        this.channel = channel;
        this.botChannel = botChannel;
        this.digitalHuman = digitalHuman;
        this.functionSkillMetaInfo = functionSkillMetaInfo;
    }

    public LLMChannelAndData(String text) {
        this.text = text;
    }
}
