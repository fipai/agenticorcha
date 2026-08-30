package com.nxin.chatbot.digital.dao;


import com.nxin.chatbot.digital.domain.function.FunctionCategory;
import com.nxin.chatbot.digital.vo.FunctionCategoryDO;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

public interface FunctionCategoryDao {
    int deleteByPrimaryKey(Long id);

    int insert(FunctionCategory record);

    int insertSelective(FunctionCategory record);

    FunctionCategory selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(FunctionCategory record);

    int updateByPrimaryKey(FunctionCategory record);

    /**
     * 通过functionId删除
     * @param id
     * @return
     */
    int deleteByFunctionId(Long id);



    /**
     * 查询
     * @param list
     * @return
     */
    @MapKey("functionId")
    Map<Long, FunctionCategoryDO> batchSelectFunctionCategoryCode(@Param("list") List<Long> list);




    List<FunctionCategory> selectFunctionCategoryCode(@Param("functionId") Long functionId);
}