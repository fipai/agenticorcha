package com.nxin.chatbot.usagequota.domain.param;

import lombok.Data;

@Data
public class ActivationStatusParam {
    private Long id;
    /** 1 开通 0 停用 */
    private Integer status;
}
