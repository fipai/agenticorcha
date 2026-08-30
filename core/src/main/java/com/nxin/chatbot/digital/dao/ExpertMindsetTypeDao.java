package com.nxin.chatbot.digital.dao;


import com.nxin.chatbot.digital.domain.ExpertMindsetType;
import com.nxin.chatbot.digital.domain.ExpertMindsetTypeParam;

import java.util.List;

public interface ExpertMindsetTypeDao {
    int deleteByPrimaryKey(Long id);

    int insert(ExpertMindsetType record);

    int insertSelective(ExpertMindsetType record);

    ExpertMindsetType selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(ExpertMindsetType record);

    int updateByPrimaryKey(ExpertMindsetType record);



    List<ExpertMindsetType> getList(ExpertMindsetTypeParam param);



}