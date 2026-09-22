package com.fip.chatbot.usagequota.dao;

import com.fip.chatbot.usagequota.domain.OrgTenantSystemConfig;
import org.apache.ibatis.annotations.Param;

public interface OrgTenantSystemConfigDao {

    int insertSelective(OrgTenantSystemConfig record);

    int updateByPrimaryKeySelective(OrgTenantSystemConfig record);

    OrgTenantSystemConfig selectByPrimaryKey(@Param("id") Long id);

    OrgTenantSystemConfig selectByProductActivationId(@Param("productActivationId") Long productActivationId);
}
