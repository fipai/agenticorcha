package com.nxin.chatbot.usagequota.domain.param;

import lombok.Data;

/**
 * 关闭 / 重开配额包（重开不可改 scheme）。
 */
@Data
public class QuotaPackageStatusParam {
    /** 1 有效 / 0 关闭 */
    private Integer status;
}
