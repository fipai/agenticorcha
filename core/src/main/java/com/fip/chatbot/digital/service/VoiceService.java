package com.fip.chatbot.digital.service;

import com.fip.chatbot.digital.domain.voice.VoiceConfig;

import java.util.List;

/**
 * @Description:
 * @Author: wenyongyuan
 * @Date: 2024/12/31
 **/
public interface VoiceService {


    /**
     * 所有声音配置
     * @return
     */
    List<VoiceConfig> selectAllVoiceConfig();
}
