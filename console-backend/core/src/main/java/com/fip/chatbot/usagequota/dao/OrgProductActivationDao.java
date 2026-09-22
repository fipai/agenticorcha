package com.fip.chatbot.usagequota.dao;

import com.fip.chatbot.usagequota.domain.OrgProductActivation;
import com.fip.chatbot.usagequota.domain.param.ProductActivationPageParam;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface OrgProductActivationDao {

    int insertSelective(OrgProductActivation record);

    int updateByPrimaryKeySelective(OrgProductActivation record);

    OrgProductActivation selectByPrimaryKey(@Param("id") Long id);

    OrgProductActivation selectByScopeAndProduct(@Param("scopeType") String scopeType,
                                                 @Param("scopeId") String scopeId,
                                                 @Param("productCode") String productCode);

    List<OrgProductActivation> selectListByScope(@Param("scopeType") String scopeType,
                                                 @Param("scopeId") String scopeId);

    int countByPage(ProductActivationPageParam param);

    List<OrgProductActivation> selectByPage(ProductActivationPageParam param);
}
