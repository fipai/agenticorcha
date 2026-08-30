package com.nxin.chatbot.enterprise.support;

/**
 * 企业端业务环境上下文（对齐 tool-auth / Home 左上角）。
 *
 * @param enterpriseId 企业 ID（必有）
 * @param groupId      企业集团 ID（必有）
 * @param factoryId    厂级 ID（可选）
 * @param systems      厂业态：1猪/2鸡/3羊/7兔/8鸭（可选，与 factoryId 成对）
 * @param factoryKey   由 systems 解析的运行时键名，如 pigFarmId（可选）
 */
public record EnterpriseOrgContext(
    Long enterpriseId,
    Long groupId,
    String factoryId,
    Integer systems,
    String factoryKey
) {
}
