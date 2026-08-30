package com.nxin.chatbot.llm.kimi.dao;

import com.nxin.chatbot.llm.kimi.domain.DigitalHumanKimiFile;
import org.springframework.stereotype.Repository;

@Repository
public interface DigitalHumanKimiFileDao {
    int deleteByPrimaryKey(String code);

    int insert(DigitalHumanKimiFile record);

    int insertSelective(DigitalHumanKimiFile record);

    DigitalHumanKimiFile selectByPrimaryKey(String code);

    int updateByPrimaryKeySelective(DigitalHumanKimiFile record);

    int updateByPrimaryKey(DigitalHumanKimiFile record);
}