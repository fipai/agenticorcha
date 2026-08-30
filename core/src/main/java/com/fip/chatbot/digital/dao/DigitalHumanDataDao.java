package com.fip.chatbot.digital.dao;

import com.fip.chatbot.digital.domain.DigitalHumanData;

public interface DigitalHumanDataDao {
    int deleteByPrimaryKey(Long id);

    int insert(DigitalHumanData record);

    int insertSelective(DigitalHumanData record);

    DigitalHumanData selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(DigitalHumanData record);

    int updateByPrimaryKey(DigitalHumanData record);

    void insertOrUpdateChatNum(DigitalHumanData record);


    /**
     * 查询问题总数
     * @return
     */
    Integer selectTotalCount();
}