package com.fip.chatbot.digital.dao;

import com.fip.chatbot.digital.domain.FdrnAlgorithm;
import com.fip.chatbot.digital.domain.FdrnAlgorithmQuery;
import java.util.List;

public interface FdrnAlgorithmMapper {
    int deleteByPrimaryKey(Long id);

    int insert(FdrnAlgorithm record);

    int insertSelective(FdrnAlgorithm record);

    FdrnAlgorithm selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(FdrnAlgorithm record);

    int updateByPrimaryKeyWithBLOBs(FdrnAlgorithm record);

    int updateByPrimaryKey(FdrnAlgorithm record);

    int selectCount(FdrnAlgorithmQuery query);

    List<FdrnAlgorithm> selectList(FdrnAlgorithmQuery query);
}