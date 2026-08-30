package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.DigitalHumanI18n;
import org.apache.ibatis.annotations.Param;
import tk.mybatis.mapper.common.Mapper;

import java.util.List;

/**
 * 数字人多语言DAO
 *
 * @author system
 */
public interface DigitalHumanI18nDao {
    
    /**
     * 根据数字人ID和语言代码查询
     *
     * @param humanId 数字人ID
     * @param languageCode 语言代码
     * @return 多语言数据
     */
    DigitalHumanI18n selectByHumanIdAndLanguage(@Param("humanId") Long humanId, 
                                                  @Param("languageCode") String languageCode);
    
    /**
     * 根据数字人ID查询所有语言数据
     *
     * @param humanId 数字人ID
     * @return 多语言数据列表
     */
    List<DigitalHumanI18n> selectByHumanId(@Param("humanId") Long humanId);
    
    /**
     * 根据数字人ID批量查询（支持多个数字人）
     *
     * @param humanIds 数字人ID列表
     * @return 多语言数据列表
     */
    List<DigitalHumanI18n> selectByHumanIds(@Param("humanIds") List<Long> humanIds);


    int updateByPrimaryKeySelective(DigitalHumanI18n i18n);

    int insertSelective(DigitalHumanI18n record);

    int deleteByPrimaryKey(Long id);
}

