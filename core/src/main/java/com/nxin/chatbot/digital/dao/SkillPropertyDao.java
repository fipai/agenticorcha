package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.SkillProperty;
import org.springframework.stereotype.Repository;

@Repository
public interface SkillPropertyDao {
    int deleteByPrimaryKey(Long id);

    int insert(SkillProperty record);

    int insertSelective(SkillProperty record);

    SkillProperty selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(SkillProperty record);

    int updateByPrimaryKey(SkillProperty record);


    SkillProperty selectBySkillId(Long skillId);
}