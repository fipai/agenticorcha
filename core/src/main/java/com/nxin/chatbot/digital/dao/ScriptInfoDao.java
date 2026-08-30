package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.arithmetic.ScriptInfo;
import org.springframework.stereotype.Repository;

@Repository
public interface ScriptInfoDao {
    int deleteByPrimaryKey(Long id);

    int insert(ScriptInfo record);

    int insertSelective(ScriptInfo record);

    ScriptInfo selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(ScriptInfo record);

    int updateByPrimaryKey(ScriptInfo record);
}