package com.nxin.chatbot.usagequota.domain.param;

import lombok.Data;

import java.util.List;

@Data
public class QuotaConfigSaveParam {
    /** 用量开通 ID；可与 productActivationId 二选一 */
    private Long activationId;
    /** 产品开通 ID；无 usage 时用于补建用量开通并授额 */
    private Long productActivationId;
    private List<QuotaConfigItemParam> configs;
}
