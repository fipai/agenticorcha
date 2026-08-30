package com.nxin.chatbot.usagequota.client;

import lombok.Builder;
import lombok.Data;

/**
 * 应用市场内网开通 {@code nxin.qlwbase.openfree.manage/1.0} 请求体。
 * <p>无签名，仅依赖内网可达；字段名与现网文档一致（含 IsFlag / OpenType 大小写）。</p>
 */
@Data
@Builder
public class AppMarketOpenFreeRequest {

    /** 规格 ID */
    private String numericalOrder;
    /** 开通模式：租赁默认 / 授权 */
    private String priceMode;
    /** 企业 ID 或个人 boId（与 OpenType 一致） */
    private String enterpriseId;
    /** 开通人用户中心 ID */
    private String customerId;
    /** 开通方式：1 系统 / 0 人工 */
    private Integer IsFlag;
    /** 是否开通到个人：1 个人 / 0 企业 */
    private Integer OpenType;
    /** 是否免费：1 免费 / 0 非免费（须填 TrialDay） */
    private Integer isFree;
    /** 开通天数；免费时忽略，传 0 */
    private Integer TrialDay;
}
