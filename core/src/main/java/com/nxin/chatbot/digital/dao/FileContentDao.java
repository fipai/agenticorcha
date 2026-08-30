package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.FileContent;

public interface FileContentDao {
    int deleteByPrimaryKey(Long fileId);

    int insert(FileContent record);

    int insertSelective(FileContent record);

    FileContent selectByPrimaryKey(Long fileId);

    int updateByPrimaryKeySelective(FileContent record);

    int updateByPrimaryKey(FileContent record);
}