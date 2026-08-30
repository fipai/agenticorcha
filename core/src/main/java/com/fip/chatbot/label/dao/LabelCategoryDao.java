package com.nxin.chatbot.label.dao;

import com.nxin.chatbot.label.domain.LabelCategory;
import com.nxin.chatbot.label.vo.CategoryDetailVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface LabelCategoryDao {
    int deleteByPrimaryKey(Long categoryId);

    int insert(LabelCategory record);

    int insertSelective(LabelCategory record);

    LabelCategory selectByPrimaryKey(Long categoryId);

    int updateByPrimaryKeySelective(LabelCategory record);

    int updateByPrimaryKey(LabelCategory record);


    /**
     * 查询全部分类
     * @return
     */
    List<CategoryDetailVo> selectAllEffectiveCategory(@Param("systemId") String systemId);


    /**
     * 查询全部二级分类
     * @return
     */
    List<CategoryDetailVo> selectAllSecondEffectiveCategory(@Param("systemId") String systemId);


    /**
     * 批量置为无效
     * @param list
     * @return
     */
    int batchInvalid(@Param("list") List<CategoryDetailVo> list);

    /**
     * 批量置为无效
     * @param list
     * @return
     */
    int batchInvalidByIdList(@Param("list") List<Long> list);

    /**
     * 有就更新 没有就新增
     * @param LabelDetailVo
     * @return
     */
    int insertOrUpdate(CategoryDetailVo LabelDetailVo);

    /**
     * 通过parentId查询categoryList
     * @param parentId
     * @return
     */
    List<LabelCategory> findSecondCategoryByParentId(@Param("parentId") Long parentId);
}