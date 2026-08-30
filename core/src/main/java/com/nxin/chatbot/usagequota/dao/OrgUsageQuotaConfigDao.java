package com.nxin.chatbot.usagequota.dao;

import com.nxin.chatbot.usagequota.domain.OrgUsageQuotaConfig;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface OrgUsageQuotaConfigDao {

    int insertSelective(OrgUsageQuotaConfig record);

    int updateByPrimaryKeySelective(OrgUsageQuotaConfig record);

    OrgUsageQuotaConfig selectByPrimaryKey(@Param("id") Long id);

    List<OrgUsageQuotaConfig> selectByActivationId(@Param("activationId") Long activationId);

    List<OrgUsageQuotaConfig> selectByPackageId(@Param("packageId") Long packageId);

    int deleteByActivationId(@Param("activationId") Long activationId);

    int deleteByPackageId(@Param("packageId") Long packageId);
}
