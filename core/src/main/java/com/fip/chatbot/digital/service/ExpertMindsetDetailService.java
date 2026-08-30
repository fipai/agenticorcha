package com.fip.chatbot.digital.service;


import com.fip.chatbot.digital.domain.ExpertMindsetDetailParam;
import com.fip.common.entity.SysResult;


/**
 * 管理：
 */
public interface ExpertMindsetDetailService {


    SysResult insertExpertMindset(ExpertMindsetDetailParam expertMindsetDetailParam);


    SysResult deleteExpertMindset(ExpertMindsetDetailParam expertMindsetDetailParam);


    SysResult getDetail(Long mindsetId);


    SysResult updateDetail(ExpertMindsetDetailParam expertMindsetDetailParam);


    /**
     * 管理：分页查询export mindset detail page list
     *
     * @return 列表
     */
    SysResult<?> getExpertMindsetDetailPageList(ExpertMindsetDetailParam expertMindsetDetailParam);


    /**
     * 获取工作流id
     * @param expertMindsetDetailParam
     * @return
     */
    SysResult getWorkFlowId(ExpertMindsetDetailParam expertMindsetDetailParam) throws Exception;


}
