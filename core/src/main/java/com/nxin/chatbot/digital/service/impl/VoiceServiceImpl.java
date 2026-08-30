package com.nxin.chatbot.digital.service.impl;

import com.nxin.chatbot.digital.dao.VoiceCofigDao;
import com.nxin.chatbot.digital.domain.voice.VoiceConfig;
import com.nxin.chatbot.digital.service.VoiceService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @Description: 声音
 * @Author: wenyongyuan
 * @Date: 2024/12/31
 **/
@Slf4j
@Service
public class VoiceServiceImpl implements VoiceService {
    @Resource
    private VoiceCofigDao voiceCofigDao;

   public List<VoiceConfig> selectAllVoiceConfig(){
       return voiceCofigDao.selectAll();
   }
}
