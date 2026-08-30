package com.nxin.chatbot.digital.service;

import com.nxin.chatbot.digital.domain.param.ActivationRecordParam;
import com.nxin.common.entity.SysResult;

public interface ActivationRecordService {


    /**
     * 添加开通记录
     * @param activationRecordParam
     * @return
     */
    SysResult addActivationRecord(ActivationRecordParam activationRecordParam);
}
