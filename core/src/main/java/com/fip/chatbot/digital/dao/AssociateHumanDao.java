package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.function.AssociateHuman;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AssociateHumanDao {
    int deleteByPrimaryKey(Long id);

    int insert(AssociateHuman record);

    int insertSelective(AssociateHuman record);

    AssociateHuman selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(AssociateHuman record);

    int updateByPrimaryKey(AssociateHuman record);


    int deleteByBusinessIdAndType(@Param("businessId") Long businessId, @Param("businessType") Integer businessType);


    /**
     * 批量插入
     * @param list
     * @return
     */
    int batchInsert(@Param("list") List<AssociateHuman> list);


    /**
     * 查询关联的数字人
     * @param businessId
     * @param businessType
     * @return
     */
    List<AssociateHuman> selectByBusinessIdAndType(@Param("businessId") Long businessId, @Param("businessType") Integer businessType);


    /**
     * 查询关联的businessId列表
     * @param humanId
     * @param businessType
     * @return
     */
    List<Long> selectBusinessIdListByHumanIdAndType(@Param("humanId") Long humanId, @Param("businessType") Integer businessType, @Param("containAll") Boolean containAll);

}