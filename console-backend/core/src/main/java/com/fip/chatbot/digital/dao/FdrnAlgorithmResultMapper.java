package com.fip.chatbot.digital.dao;

import com.fip.chatbot.digital.domain.FdrnAlgorithmResult;

public interface FdrnAlgorithmResultMapper {
    int insert(FdrnAlgorithmResult record);

    int insertSelective(FdrnAlgorithmResult record);

    int updateByPrimaryKeySelective(FdrnAlgorithmResult record);

    int updateByIdAndVersions(FdrnAlgorithmResult record);

    FdrnAlgorithmResult selectByPrimaryKey(Long id);


    FdrnAlgorithmResult selectLatestByFdrnAlgorithmId(Long fdrnAlgorithmId);
}