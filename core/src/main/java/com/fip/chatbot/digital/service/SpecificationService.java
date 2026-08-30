package com.fip.chatbot.digital.service;

import com.fip.chatbot.digital.domain.SpecificationInfo;
import com.fip.chatbot.digital.vo.ManageSpecificationParam;
import com.fip.common.entity.SysResult;

public interface SpecificationService {
    /**
     * 新增版本
     *
     * @param specification
     * @return
     */
    SysResult<?> add(Long userId, String userName, SpecificationInfo specification);


    /**
     * 更新版本
     *
     * @param specification
     * @return
     */
    SysResult<?> update(Long userId, String userName, SpecificationInfo  specification);


    /**
     * 删除版本
     *
     * @param specificationId
     * @return
     */
    SysResult<?> delete(Long userId, Long specificationId);


    /**
     * 查询版本分页列表
     *
     * @param manageSpecificationParam
     * @return
     */
    SysResult<?> selectPageList(Long userId, ManageSpecificationParam manageSpecificationParam);


}

