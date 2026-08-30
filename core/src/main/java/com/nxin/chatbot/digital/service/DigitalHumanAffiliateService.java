package com.nxin.chatbot.digital.service;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import com.nxin.chatbot.digital.domain.DigitalHumanAffiliate;
import com.nxin.chatbot.digital.vo.DigitalHumanAffiliateVo;
import com.nxin.common.entity.SysResult;
import com.nxin.common.entity.UserVo;

import java.util.List;

public interface DigitalHumanAffiliateService {
    /**
     * 1、获取附属数字人列表
     *
     * @param code 数字人编号
     * @return SysResult
     */
    SysResult<?> getDigitalHumanAffiliateList(String code);

    /**
     * 2、新增附属数字人关系
     *
     * @param code           数字人编号
     * @param affiliateCodes affiliateCodes
     * @param userVo         userVo
     * @return SysResult
     */
    SysResult<?> addAffiliateDigitalHuman(String code, List<String> affiliateCodes, UserVo userVo);

    /**
     * 3、管理：编辑附属数字人排序
     *
     * @param digitalHumanAffiliate 关系参数
     * @return 数字人
     */
    SysResult<?> updateDigitalHumanAffiliate(DigitalHumanAffiliate digitalHumanAffiliate);

    /**
     * 4、管理：删除附属数字人接口
     *
     * @param code   数字人code
     * @param ids    附属数字人关系id 列表
     * @param userVo userVo
     * @return 数字人
     */
    SysResult<?> deleteDigitalHumanAffiliate(String code, List<Long> ids, UserVo userVo);
    /**
     * 5、管理：获取可用数字人接口：返回绑定状态
     * @return 数字人列表
     */
    List<DigitalHumanAffiliateVo> getDigitalHumanListForAffiliate(String code, String name);
}
