package com.nxin.chatbot.digital.dao;


import com.nxin.chatbot.digital.domain.ExpertMindsetDetail;
import com.nxin.chatbot.digital.domain.ExpertMindsetDetailParam;
import com.nxin.chatbot.digital.vo.ExpertMindsetDetailVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExpertMindsetDetailDao {
    int deleteByPrimaryKey(Long id);

    int insert(ExpertMindsetDetail record);

    int insertSelective(ExpertMindsetDetail record);

    ExpertMindsetDetail selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(ExpertMindsetDetail record);

    int updateByPrimaryKey(ExpertMindsetDetail record);


    /**
     * 查询总数
     *
     * @param expertMindsetDetailParam
     * @return
     */
    int selectTotalAmount(ExpertMindsetDetailParam expertMindsetDetailParam);


    /**
     * 分页查询
     *
     * @param expertMindsetDetailParam
     * @return
     */
    List<ExpertMindsetDetailVo> selectPageList(ExpertMindsetDetailParam expertMindsetDetailParam);


    /**
     * 通过mindsetType查询
     * @param mindsetType
     * @return
     */
    List<ExpertMindsetDetailVo> selectListByType(Long mindsetType);



    ExpertMindsetDetail selectByName(@Param("name") String mindsetName);
}