package com.fip.agenticorcha.console.integration.fip;

/**
 * 发给 direct-llm {@code /fast_direct_llm} 的一次请求。
 *
 * <p>字段是「我们这次想干什么」，不是 direct-llm 的完整契约 ——
 * 契约里其余字段（fileUrl / fileType / deepThinking / datasetToken / workflowDetail…）
 * 全部省略，交给 direct-llm 自己的默认值。
 *
 * <p>{@code userId} / {@code enterpriseId} / {@code groupId} 用 int：
 * direct-llm 的 {@code Env} 就是 int，且默认 0。console 的租户是 slug，
 * 推不出 int，所以这里一律 0 —— direct-llm 真实路径只在日志与
 * {@code query, request.env.enterprise_id} 处读它，不会据此改判定。
 */
public record DirectLlmChatRequest(
        String conversationId,
        String feedbackId,
        String roleName,
        String roleSettings,
        String modelName,
        String temperature,
        String userContent,
        int userId,
        int enterpriseId,
        int groupId) {
}
