package com.nxin.chatbot.conversation.support;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.domain.ChatMessageConversation;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import com.nxin.chatbot.rasa.vo.WebhookVo;

/**
 * 会话组织维（企业 / 业务集团）写入辅助。
 * <p>{@code group_id} 对应 {@link WebhookVo#getGroupId()}（业务集团），
 * 与会话文件夹 {@code chat_message_conversation.group_id} 同名不同义。</p>
 * <p>未设置统一落库 {@link #UNSET_ORG_ID}（{@code "0"}）。</p>
 */
public final class ConversationOrgAttrsSupport {

    /** 企业/集团未设置占位（与表 DEFAULT 一致） */
    public static final String UNSET_ORG_ID = "0";

    private ConversationOrgAttrsSupport() {
    }

    public static String normalizeOrgId(String raw) {
        String value = StringUtils.trimToEmpty(raw);
        if (StringUtils.isBlank(value) || UNSET_ORG_ID.equals(value)) {
            return UNSET_ORG_ID;
        }
        return value;
    }

    public static boolean isUnset(String orgId) {
        return StringUtils.isBlank(orgId) || UNSET_ORG_ID.equals(orgId.trim());
    }

    public static void applyFromWebhook(ChatMessageHistory history, WebhookVo webhookVo) {
        if (history == null || webhookVo == null) {
            return;
        }
        history.setEnterpriseId(normalizeOrgId(webhookVo.getEnterpriseId()));
        history.setGroupId(normalizeOrgId(webhookVo.getGroupId()));
    }

    public static void applyFromConversation(ChatMessageHistory history, ChatMessageConversation conversation) {
        if (history == null || conversation == null) {
            return;
        }
        history.setEnterpriseId(normalizeOrgId(conversation.getEnterpriseId()));
        // 会话表 group_id 是文件夹，不能当业务集团；缺省写 0
        if (history.getGroupId() == null || isUnset(history.getGroupId())) {
            history.setGroupId(UNSET_ORG_ID);
        }
    }

    /**
     * Token 行写入组织维：优先 WebhookVo，其次 History；insert 强制写入，update 仅补未设置。
     */
    public static void applyToToken(ChatMessageToken row, WebhookVo webhookVo, ChatMessageHistory history, boolean insert) {
        if (row == null) {
            return;
        }
        String enterpriseId = firstConfigured(
                webhookVo != null ? webhookVo.getEnterpriseId() : null,
                history != null ? history.getEnterpriseId() : null);
        String groupId = firstConfigured(
                webhookVo != null ? webhookVo.getGroupId() : null,
                history != null ? history.getGroupId() : null);
        if (insert || isUnset(row.getEnterpriseId())) {
            row.setEnterpriseId(enterpriseId);
        }
        if (insert || isUnset(row.getGroupId())) {
            row.setGroupId(groupId);
        }
    }

    /**
     * History 缺组织维时，用 WebhookVo 回填（Token 回调时刻补齐）。
     *
     * @return true 表示需要落库更新
     */
    public static boolean fillHistoryIfBlank(ChatMessageHistory history, WebhookVo webhookVo) {
        if (history == null || webhookVo == null) {
            return false;
        }
        boolean changed = false;
        if (isUnset(history.getEnterpriseId()) && !isUnset(webhookVo.getEnterpriseId())) {
            history.setEnterpriseId(normalizeOrgId(webhookVo.getEnterpriseId()));
            changed = true;
        }
        if (isUnset(history.getGroupId()) && !isUnset(webhookVo.getGroupId())) {
            history.setGroupId(normalizeOrgId(webhookVo.getGroupId()));
            changed = true;
        }
        return changed;
    }

    private static String firstConfigured(String first, String second) {
        if (!isUnset(first)) {
            return normalizeOrgId(first);
        }
        if (!isUnset(second)) {
            return normalizeOrgId(second);
        }
        return UNSET_ORG_ID;
    }
}
