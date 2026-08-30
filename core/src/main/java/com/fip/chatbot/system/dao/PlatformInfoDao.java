package com.nxin.chatbot.system.dao;


import com.nxin.chatbot.system.domain.PlatformInfo;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface PlatformInfoDao {
    int deleteByPrimaryKey(Long id);

    int insert(PlatformInfo record);

    int insertSelective(PlatformInfo record);

    PlatformInfo selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(PlatformInfo record);

    int updateByPrimaryKey(PlatformInfo record);


    /**
     * 查询所有
     *
     * @return
     */
    List<PlatformInfo> selectAllPlatform(@Param("status") Boolean status);
}