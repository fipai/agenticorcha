package com.nxin.chatbot.business.dao;

import com.nxin.chatbot.business.domain.BusinessObject;
import com.nxin.chatbot.business.domain.param.BusinessObjectParam;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface BusinessObjectDao {
    int deleteByPrimaryKey(Long id);

    int insert(BusinessObject record);

    int insertSelective(BusinessObject record);

    BusinessObject selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(BusinessObject record);

    int updateByPrimaryKey(BusinessObject record);


    /**
     * 分页查询（总数）
     * @param businessObjectParam
     * @return
     */
    Integer getBusinessObjectListCountTotal(BusinessObjectParam businessObjectParam);


    /**
     * 分页查询（列表）
     * @param businessObjectParam
     * @return
     */
    List<BusinessObject> getBusinessObjectList(BusinessObjectParam businessObjectParam);


    /**
     * 批量置为无效
     * @param ids
     * @param boId
     * @param userName
     * @return
     */
    int deleteByIds(@Param("ids") List<Long> ids, @Param("boId") Long boId, @Param("userName") String userName);


    /**
     * 查询数量
     * @param businessObjectParam
     * @return
     */
    Integer selectCount(BusinessObjectParam businessObjectParam);


    /**
     * 通过objectId和objectType查询
     * @param objectId
     * @param objectType
     * @return
     */
    BusinessObject selectByObjectIdAndType(@Param("objectId") String objectId, @Param("objectType")Integer objectType);

}