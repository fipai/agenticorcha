package com.nxin.chatbot.label.dao;

import com.nxin.chatbot.label.domain.LabelFeedback;
import com.nxin.chatbot.label.vo.LabelDetailVo;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

public interface LabelFeedbackDao {
    int deleteByPrimaryKey(Long labelId);

    int insert(LabelFeedback record);

    int insertSelective(LabelFeedback record);

    LabelFeedback selectByPrimaryKey(Long labelId);

    int updateByPrimaryKeySelective(LabelFeedback record);

    int updateByPrimaryKey(LabelFeedback record);


    LabelFeedback selectByNameAndCategoryId(@Param("name") String name, @Param("categoryId") Long categoryId);


    /**
     * 查询标签
     * @param systemId
     * @return
     */
    List<LabelDetailVo> findList(@Param("systemId") String systemId, @Param("labelDetailVo")LabelDetailVo labelDetailVo);


    /**
     * 查询标签详情
     * @param systemId
     * @return
     */
    LabelDetailVo findLabelInfo(@Param("systemId") String systemId, @Param("labelId")Long labelId);


    /**
     * 通过label id 集合批量查询
     * @param list
     * @return
     */
    @MapKey("labelId")
    Map<Long, LabelDetailVo> findMapByLabelIdList(@Param("list")List<Long> list);
}