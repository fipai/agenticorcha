package com.nxin.chatbot.file.dao;

import com.nxin.chatbot.file.domain.UploadFileInfo;
import com.nxin.chatbot.file.domain.UploadFileInfoParam;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface UploadFileInfoDao {
    int deleteByPrimaryKey(Long id);

    int insert(UploadFileInfo record);

    int insertSelective(UploadFileInfo record);

    UploadFileInfo selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(UploadFileInfo record);

    int updateByPrimaryKey(UploadFileInfo record);

    /**
     * 分页查询：数量
     */
    Integer selectPageCountByBusinessType(UploadFileInfoParam param);

    /**
     * 分页查询：列表
     */
    List<UploadFileInfo> selectPageListByBusinessType(UploadFileInfoParam param);
}