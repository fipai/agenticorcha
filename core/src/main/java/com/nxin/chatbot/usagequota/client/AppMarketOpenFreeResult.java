package com.nxin.chatbot.usagequota.client;

import lombok.Data;

/**
 * 应用市场内网开通结果。
 */
@Data
public class AppMarketOpenFreeResult {

    private boolean success;
    private String msg;
    private String externalOrderNo;
    private String rawResponse;

    public static AppMarketOpenFreeResult ok(String externalOrderNo, String raw) {
        AppMarketOpenFreeResult r = new AppMarketOpenFreeResult();
        r.success = true;
        r.externalOrderNo = externalOrderNo;
        r.rawResponse = raw;
        return r;
    }

    public static AppMarketOpenFreeResult fail(String msg, String raw) {
        AppMarketOpenFreeResult r = new AppMarketOpenFreeResult();
        r.success = false;
        r.msg = msg;
        r.rawResponse = raw;
        return r;
    }
}
