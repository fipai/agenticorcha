package com.nxin.chatbot.sensitiveWord.support;

import com.alibaba.fastjson2.JSONObject;

/**
 * 问题侧一次审核编排结果（文字/图片可各落一条库记录）。
 */
public record QuestionModerationOutcome(
    JSONObject mergedResult,
    JSONObject textResult,
    JSONObject imageResult,
    boolean textChecked,
    boolean imageChecked,
    String textContentForStore,
    String imageContentForStore
) {

    public static QuestionModerationOutcome notConfigured() {
        JSONObject pass = passResult();
        return new QuestionModerationOutcome(pass, pass, pass, false, false, "", "");
    }

    private static JSONObject passResult() {
        JSONObject pass = new JSONObject();
        pass.put("result", false);
        return pass;
    }
}
