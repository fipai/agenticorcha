package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.function.ActivationRecord;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ActivationRecordDao {
    int deleteByPrimaryKey(Long id);

    int insert(ActivationRecord record);

    int insertSelective(ActivationRecord record);

    ActivationRecord selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(ActivationRecord record);

    int updateByPrimaryKey(ActivationRecord record);


    /**
     * 根据企业id和功能id查询开通记录
     * @param enterpriseId 企业id
     * @param functionId 功能id
     * @return 开通记录
     */
    List<ActivationRecord> selectByEnterpriseIdAndFunctionId(@Param("enterpriseId") Long enterpriseId, @Param("functionId") Long functionId);


    /**
     * 根据企业id和功能id列表查询开通记录
     * @param enterpriseId 企业id
     * @param functionIdList 功能id列表
     * @return 开通记录列表
     */
    List<ActivationRecord> selectByFunctionIdList(@Param("enterpriseId") Long enterpriseId, @Param("functionIdList") List<Long> functionIdList);


     /**
      * 批量插入开通记录
      * @param activationRecordList 开通记录列表
      * @return 影响行数
      */
     int batchInsert(List<ActivationRecord> activationRecordList);

}