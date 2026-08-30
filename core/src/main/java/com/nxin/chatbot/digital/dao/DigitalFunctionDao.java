package com.nxin.chatbot.digital.dao;


import com.nxin.chatbot.digital.domain.function.DigitalFunction;
import com.nxin.chatbot.digital.vo.DigitalFunctionVo;
import com.nxin.chatbot.digital.vo.FunctionSimpleDetailVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface DigitalFunctionDao {
    int deleteByPrimaryKey(Long id);

    int insert(DigitalFunction record);

    int insertSelective(DigitalFunction record);

    DigitalFunction selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(DigitalFunction record);

    int updateByPrimaryKey(DigitalFunction record);


    List<DigitalFunction> selectByFunctionCode(@Param("functionCode") String functionCode);


    /**
     * 获取数字人绑定的功能列表
     *
     * @param humanId 数字人id
     * @return 接口集合
     */
    List<DigitalFunctionVo> getFunctionListByHumanId(Long humanId);


    /**
     * 获取数字人绑定数据(限定了功能列表分类)
     * sql联查有使用 别轻易改动
     *
     * @param humanId 数字人id
     * @return 接口集合
     */
    List<FunctionSimpleDetailVo> getDefaultFunctionSimpleListByHumanId(@Param("humanId") Long humanId);


    /**
     * 获取绑定的功能 id 列表（联查 {@code function_detail}）。
     *
     * @param isFarmFunction 仅 {@code Boolean.TRUE} 时追加场级条件；{@code false}/{@code null} 不按场级过滤
     */
    List<Long> selectEnterpriseActivatedFunctionIdList(@Param("humanId") Long humanId, @Param("categoryType") String categoryType,
                                                                      @Param("isFarmFunction") Boolean isFarmFunction, @Param("enterpriseId") Long enterpriseId);


    /**
     * 获取关联的功能 id 列表（联查 {@code function_detail}）。
     *
     * @param isFarmFunction 仅 {@code Boolean.TRUE} 时追加场级条件；{@code false}/{@code null} 不按场级过滤
     */
    List<Long> selectAssociateFunctionIdList(@Param("humanId") Long humanId, @Param("categoryType") String categoryType,
                                                    @Param("isFarmFunction") Boolean isFarmFunction, @Param("enterpriseId") Long enterpriseId, @Param("relationId") Long relationId);

    /**
     * 通过humanId删除
     *
     * @param id
     * @return
     */
    int deleteByHumanId(Long id);


    /**
     * 通过human和strategy 查询
     *
     * @param humanId
     * @param functionCode
     * @return
     */
    DigitalFunction selectByHumanIdAndFunctionCode(@Param("humanId") Long humanId, @Param("functionCode") String functionCode);


    /**
     * 批量获取数字人绑定数据
     *
     * @param list 数字人id 集合
     * @return 接口集合
     */
    List<FunctionSimpleDetailVo> batchGetFunctionList(@Param("humanIdList") List<Long> list);

    /**
     * 批量查询
     * @param list
     * @return
     */
    List<DigitalFunction> selectByFunctionCodeList(@Param("functionCodeList") List<String> list);
}
