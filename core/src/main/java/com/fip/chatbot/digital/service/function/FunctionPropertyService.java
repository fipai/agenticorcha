package com.nxin.chatbot.digital.service.function;

import com.nxin.chatbot.digital.domain.param.FunctionPropertyParam;

public interface FunctionPropertyService {
    /**
     * 保存技能属性
     * @param param
     * @param boId
     * @return
     */
    void saveOrUpdateFunctionProperty(FunctionPropertyParam param, Long boId, Long functionId);

    /**
     * 若尚无 {@code function_property} 行则插入占位记录（默认顺序执行等），已有行则不修改。
     * <p>用于非技能广场功能在管理端未携带属性块保存时，仍能绑技能、组装猪小慧 meta；避免用空入参走
     * {@link #saveOrUpdateFunctionProperty} 覆盖运营字段。</p>
     *
     * @param functionId 功能主键
     * @param boId       操作人
     */
    void ensureFunctionPropertyPlaceholder(Long functionId, Long boId);

    /**
     * 删除技能属性
     * @param functionId
     * @return
     */
    int deleteByFunctionId(Long functionId);



     /**
      * 查询技能属性
      * @param functionId
      * @return
      */
    FunctionPropertyParam selectPropertyParam(Long functionId);
}
