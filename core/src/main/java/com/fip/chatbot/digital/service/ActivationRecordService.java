package com.fip.chatbot.digital.service;

import com.fip.chatbot.digital.domain.param.ActivationRecordParam;
import com.fip.common.entity.SysResult;

public interface ActivationRecordService {


    /**
     * 添加开通记录
     * @param activationRecordParam
     * @return
     */
    SysResult addActivationRecord(ActivationRecordParam activationRecordParam);
}
