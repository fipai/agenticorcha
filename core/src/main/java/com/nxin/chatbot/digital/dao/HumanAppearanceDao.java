package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.HumanAppearance;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface HumanAppearanceDao {
    int deleteByPrimaryKey(Long id);

    int insert(HumanAppearance record);

    int insertSelective(HumanAppearance record);

    HumanAppearance selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(HumanAppearance record);

    int updateByPrimaryKey(HumanAppearance record);

    int deleteByHumanId(@Param("humanId") Long humanId);


    /**
     * 批量插入
     * @param list
     * @return
     */
    int insertOfBatch(@Param("list") List<HumanAppearance> list);


    /**
     * 通过数字人查询
     * @param humanId
     * @return
     */
    List<HumanAppearance> selectByHumanId(@Param("humanId")Long humanId);

    /**
     * 通过数字人查询(简介--全部)
     * @param humanId
     * @return
     */
    List<HumanAppearance> selectAllSimpleByHumanId(@Param("humanId")Long humanId);

    /**
     * 通过数字人查询(简介版--选中的)
     * @param humanId
     * @return
     */
    List<HumanAppearance> selectSelectedSimpleByHumanId(@Param("humanId")Long humanId);

}