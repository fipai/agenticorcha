package com.nxin.chatbot.digital.dao;


import com.nxin.chatbot.digital.domain.DigitalExpertMindset;
import com.nxin.chatbot.digital.vo.DigitalExpertMindsetVo;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface DigitalExpertMindsetDao {
    int deleteByPrimaryKey(Long id);

    int insert(DigitalExpertMindset record);

    int insertSelective(DigitalExpertMindset record);

    DigitalExpertMindset selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(DigitalExpertMindset record);

    int updateByPrimaryKey(DigitalExpertMindset record);


    List<DigitalExpertMindsetVo> getExpertMindsetListByHumanId(Long humanId);


    /**
     * 通过human和strategy 查询
     * @param humanId
     * @param mindsetId
     * @return
     */
    DigitalExpertMindset selectByHumanIdAndMindsetId(@Param("humanId") Long humanId, @Param("mindsetId") Long mindsetId);


    /**
     * 通过mindsetType 查询
     * @param mindsetType
     * @return
     */
    List<DigitalExpertMindsetVo> getExpertMindsetListByMindsetType(Long mindsetType);



    List<DigitalExpertMindset> selectByMindsetId(@Param("mindsetId") Long mindsetId);


}