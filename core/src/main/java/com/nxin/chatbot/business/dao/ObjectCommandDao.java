package com.nxin.chatbot.business.dao;

import com.nxin.chatbot.business.domain.ObjectCommand;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ObjectCommandDao {
    int deleteByPrimaryKey(Long id);

    int insert(ObjectCommand record);

    int insertSelective(ObjectCommand record);

    ObjectCommand selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(ObjectCommand record);

    int updateByPrimaryKey(ObjectCommand record);


    ObjectCommand selectByCommandAndBusiness(@Param("businessId") Long businessId, @Param("commandId") Long commandId);
}