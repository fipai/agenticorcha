package com.nxin.chatbot.usagequota.dao;



import com.nxin.chatbot.usagequota.domain.OrgUsageQuotaPackage;

import org.apache.ibatis.annotations.Param;



import java.util.List;



public interface OrgUsageQuotaPackageDao {



    int insertSelective(OrgUsageQuotaPackage record);



    int updateByPrimaryKeySelective(OrgUsageQuotaPackage record);



    OrgUsageQuotaPackage selectByPrimaryKey(@Param("id") Long id);



    List<OrgUsageQuotaPackage> selectByProductActivationId(@Param("productActivationId") Long productActivationId);



    List<OrgUsageQuotaPackage> selectByScope(@Param("scopeType") String scopeType,

                                             @Param("scopeId") String scopeId);

    /** status=1 且未过期，按 priority 升序（校验候选） */
    List<OrgUsageQuotaPackage> selectActiveByScope(@Param("scopeType") String scopeType,
                                                   @Param("scopeId") String scopeId);

    Integer selectMaxPriorityByScope(@Param("scopeType") String scopeType,

                                     @Param("scopeId") String scopeId);



    int updateStatusByProductActivationId(@Param("productActivationId") Long productActivationId,

                                          @Param("status") Integer status,

                                          @Param("updateBy") Long updateBy);

}


