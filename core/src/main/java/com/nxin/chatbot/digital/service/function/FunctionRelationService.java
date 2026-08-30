package com.nxin.chatbot.digital.service.function;

import com.nxin.chatbot.digital.domain.param.FunctionRelationParam;

/**
 * @Description: 功能分类
 * @Author: wenyongyuan
 * @Date: 2024/7/22
 **/
public interface FunctionRelationService {


    /**
     * 更新关联关系
     * @param param
     * @param boId
     */
    void  updateHomepageFunctionRelation(FunctionRelationParam param, Long boId);
}
