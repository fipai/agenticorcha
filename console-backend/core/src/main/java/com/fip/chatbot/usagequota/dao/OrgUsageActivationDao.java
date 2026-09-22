package com.fip.chatbot.usagequota.dao;

import com.fip.chatbot.usagequota.domain.OrgUsageActivation;
import org.apache.ibatis.annotations.Param;

public interface OrgUsageActivationDao {

    int insertSelective(OrgUsageActivation record);

    int updateByPrimaryKeySelective(OrgUsageActivation record);

    OrgUsageActivation selectByPrimaryKey(@Param("id") Long id);

    OrgUsageActivation selectByScope(@Param("scopeType") String scopeType,
                                     @Param("scopeId") String scopeId);

    OrgUsageActivation selectByProductActivationId(@Param("productActivationId") Long productActivationId);

    int updateStatusByProductActivationId(@Param("productActivationId") Long productActivationId,
                                          @Param("status") Integer status,
                                          @Param("updateBy") Long updateBy);
}
