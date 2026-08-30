package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.SpecificationInfo;
import com.nxin.chatbot.digital.vo.CommandVo;
import com.nxin.chatbot.digital.vo.ManageCommandParam;
import com.nxin.chatbot.digital.vo.ManageSpecificationParam;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface SpecificationInfoDao {
    int deleteByPrimaryKey(Long id);

    int insert(SpecificationInfo record);

    int insertSelective(SpecificationInfo record);

    SpecificationInfo selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(SpecificationInfo record);

    int updateByPrimaryKey(SpecificationInfo record);


    /**
     * 置为无效
     * @param id
     * @return
     */
    int invalid(@Param("id") Long id);


    /**
     * 查询数量
     * @param param
     * @return
     */
    int selectAmount(ManageSpecificationParam param);



    /**
     * 分页查询
     * @param param
     * @return
     */
    List<CommandVo> selectPageList(ManageSpecificationParam param);



    SpecificationInfo selectByName(String name);

}