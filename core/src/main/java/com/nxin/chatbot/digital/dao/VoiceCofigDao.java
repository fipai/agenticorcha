package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.voice.VoiceConfig;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface VoiceCofigDao {
    int deleteByPrimaryKey(Long id);

    int insert(VoiceConfig record);

    int insertSelective(VoiceConfig record);

    VoiceConfig selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(VoiceConfig record);

    int updateByPrimaryKey(VoiceConfig record);


    List<VoiceConfig> selectAll();
}