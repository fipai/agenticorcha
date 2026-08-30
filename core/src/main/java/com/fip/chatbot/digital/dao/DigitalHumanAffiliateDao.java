package com.nxin.chatbot.digital.dao;

import com.nxin.chatbot.digital.domain.DigitalHumanAffiliate;
import org.apache.ibatis.annotations.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DigitalHumanAffiliateDao {
    int deleteByPrimaryKey(Long id);

    int insert(DigitalHumanAffiliate record);

    int insertSelective(DigitalHumanAffiliate record);

    DigitalHumanAffiliate selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(DigitalHumanAffiliate record);

    int updateByPrimaryKey(DigitalHumanAffiliate record);

    /**
     * 获取附属数字人列表->简单返回
     * @param code 数字人code
     * @return 附属数字人列表
     */
    List<DigitalHumanAffiliate> getDigitalHumanAffiliateListByHumanCode(String code);


    int insertBatchSelective(List<DigitalHumanAffiliate> records);

    int deleteBatchByIds(List<Long> ids);

    List<Long> getDigitalHumanAffiliateListByHumanCodeAndIds(@Param("code")String code, @Param("ids")List<Long> ids);
}