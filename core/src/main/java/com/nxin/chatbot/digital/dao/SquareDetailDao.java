package com.nxin.chatbot.digital.dao;


import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.param.FunctionDetailParam;
import com.nxin.chatbot.digital.vo.FunctionDetailVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface SquareDetailDao {
    int deleteByPrimaryKey(Long id);

    int insert(FunctionDetail record);

    int insertSelective(FunctionDetail record);

    FunctionDetail selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(FunctionDetail record);

    int updateByPrimaryKey(FunctionDetail record);

    /**
     * 查询最大排序
     * @return
     */
    Integer selectMaxOrder();

    /**
     * 查询总数
     *
     * @param functionDetailParam
     * @return
     */
    int selectTotalAmount(FunctionDetailParam functionDetailParam);

    /**
     * 查询总数
     *
     * @param functionDetailParam
     * @return
     */
    int selectTotalAmountByCategory(FunctionDetailParam functionDetailParam);


    /**
     * 分页查询
     *
     * @param functionDetailParam
     * @return
     */
    List<FunctionDetail> selectPageList(FunctionDetailParam functionDetailParam);


    /**
     * 分页查询
     *
     * @param functionDetailParam
     * @return
     */
    List<FunctionDetail> selectPageListByCategory(FunctionDetailParam functionDetailParam);


    /**
     * 置为无效
     * @param code
     * @return
     */
    int updateStateByCode(@Param("code") String code, @Param("state") int state);


    int deleteByCode(@Param("code") String code);

    /**
     * 通过list查询
     * @param list
     * @return
     */
    List<FunctionDetail> selectBatchOfId(@Param("list") List<Long> list);


    FunctionDetail selectByCode(@Param("code") String code);


    /**
     * 查询技能详情
     * @param list
     * @param categoryCodeList
     * @return
     */
    List<FunctionDetailVo> selectVoListByIdList(@Param("list") List<Long> list, @Param("categoryCodeList") List<String> categoryCodeList);

    /**
     * 查询技能详情总数(仅查询功能广场)
     * @param categoryCodeList
     * @return
     */
    int  selectSquareVoCount(@Param("categoryCodeList") List<String> categoryCodeList);

    /**
     * 查询技能广场首页（根据业务类型）
     * 限制了每个分类下最多返回的数量（6条）
     * @param isFarm
     * @param businessTypeList
     * @return
     */
    List<FunctionDetailVo> selectSquareHomePageOfBusinessType(@Param("isFarm") Boolean isFarm, @Param("businessTypeList") List<String> businessTypeList);


    /**
     * 查询技能广场首页（根据业务类型）
     * 限制了每个分类下最多返回的数量（6条）
     * @param isFarm
     * @return
     */
    List<FunctionDetailVo> selectSquareHomePageOfHomepageFunction(@Param("isFarm") Boolean isFarm);


    /**
     *
     * @param isFarm
     * @param businessTypeList
     * @param pageNum
     * @param pageSize
     * @param name
     * @param enterpriseId 企业id为0时不查询功能
     * @return
     */
    List<FunctionDetailVo> selectSquarePageInfoByBusinessType(@Param("isFarm") Boolean isFarm,
                                                @Param("businessTypeList") List<String> businessTypeList,
                                                @Param("pageNum") Integer pageNum,
                                                @Param("pageSize") Integer pageSize,
                                                @Param("name")String name,
                                                @Param("enterpriseId") Long enterpriseId
    );



    /**
     * 根据分类分页查询总数
     * @param isFarm
     * @param businessTypeList
     * @param pageNum
     * @param pageSize
     * @param name
     * @return
     */
    Integer selectSquarePageCountByBusinessType(@Param("isFarm") Boolean isFarm,
                                                @Param("businessTypeList") List<String> businessTypeList,
                                                @Param("pageNum") Integer pageNum,
                                                @Param("pageSize") Integer pageSize,
                                                @Param("name")String name,
                                                @Param("enterpriseId") Long enterpriseId
    );

    /**
     * 根据分类分页查询总数
     * @param isFarm
     * @param businessTypeList
     * @param pageNum
     * @param pageSize
     * @param name
     * @return
     */
    Integer selectSquarePageCountByHomepageFunction(@Param("isFarm") Boolean isFarm,
                                                @Param("typeList") List<String> businessTypeList,
                                                @Param("pageNum") Integer pageNum,
                                                @Param("pageSize") Integer pageSize,
                                                @Param("name")String name,
                                                @Param("enterpriseId") Long enterpriseId);


    List<FunctionDetailVo> selectSquarePageInfoByHomepageFunction(@Param("isFarm") Boolean isFarm,
                                                              @Param("typeList") List<String> businessTypeList,
                                                              @Param("pageNum") Integer pageNum,
                                                              @Param("pageSize") Integer pageSize,
                                                              @Param("name")String name,
                                                              @Param("enterpriseId") Long enterpriseId
    );


    /**
     * 查询功能详情
     * @param functionCode
     * @return
     */
    FunctionDetailVo selectVoDetail(@Param("functionCode") String functionCode);

}