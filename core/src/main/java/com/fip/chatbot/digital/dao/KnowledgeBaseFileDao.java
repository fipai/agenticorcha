package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.KnowledgeBaseFile;

public interface KnowledgeBaseFileDao {
    int deleteByPrimaryKey(Long fileId);

    int insert(KnowledgeBaseFile record);

    int insertSelective(KnowledgeBaseFile record);

    KnowledgeBaseFile selectByPrimaryKey(Long fileId);

    int updateByPrimaryKeySelective(KnowledgeBaseFile record);

    int updateByPrimaryKey(KnowledgeBaseFile record);
}