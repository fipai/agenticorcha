package com.nxin.chatbot.digital.service;

import java.util.List;

public interface AssociateHumanService {


    /**
     * 更新关联数字人
     * @param businessId 业务id
     * @param businessType 业务类型
     * @param humanIdList 数字人id列表
     * @param boId 操作人id
     */
    void updateAssociateHuman(Long businessId, Integer businessType, List<Long> humanIdList, Long boId);


    /**
     * 删除关联数字人
     * @param businessId 业务id
     * @param businessType 业务类型
     * @return 删除数量
     */
    int deleteByBusinessIdAndType(Long businessId, Integer businessType);

    /**
     * {@code associate_human} 中 {@code business_type=1}（功能）且 {@code status=1} 的 function_id；
     * 含 {@code human_id=0}（全部数字人）的全局绑定。
     *
     * @param humanId 当前数字人 id
     * @return 去重后的 function_id；无数据或 {@code humanId} 为空时为空列表
     */
    List<Long> listActiveFunctionIdsByHumanId(Long humanId);
}
