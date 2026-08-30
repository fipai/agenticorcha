package com.nxin.chatbot.digital.support;

import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.conversation.domain.ChatMessageHistory;
import com.nxin.chatbot.conversation.domain.ChatMessageToken;
import com.nxin.chatbot.digital.vo.ReplyTimingDetailVo;
import com.nxin.chatbot.llm.support.ReplyTimingContext;
import com.nxin.chatbot.llm.support.ResolvedChannelSupport;

public final class ReplyTimingChannelEnrichSupport {

    private ReplyTimingChannelEnrichSupport() {
    }

    public static void enrichContext(ReplyTimingContext ctx, ChatMessageHistory history, ChatMessageToken token) {
        if (ctx == null) {
            return;
        }
        applyHistory(ctx, history);
        applyToken(ctx, token);
    }

    public static void enrichDetail(ReplyTimingDetailVo vo, ChatMessageHistory history, ChatMessageToken token) {
        if (vo == null) {
            return;
        }
        if (StringUtils.isBlank(vo.getChannelSource()) && history != null && history.getRoleType() != null) {
            vo.setChannelSource(ResolvedChannelSupport.resolveChannelSource(history.getRoleType().byteValue()));
        }
        if (token != null) {
            if (StringUtils.isBlank(vo.getChannelSource()) && StringUtils.isNotBlank(token.getChannelSource())) {
                vo.setChannelSource(token.getChannelSource().trim());
            }
            if (StringUtils.isBlank(vo.getChannelName()) && StringUtils.isNotBlank(token.getModelName())) {
                vo.setChannelName(token.getModelName().trim());
            }
        }
    }

    public static boolean needsChannelEnrich(ReplyTimingDetailVo vo) {
        return vo != null
                && (StringUtils.isBlank(vo.getChannelName())
                || StringUtils.isBlank(vo.getChannelSource())
                || StringUtils.isBlank(vo.getChannelImpl()));
    }

    private static void applyHistory(ReplyTimingContext ctx, ChatMessageHistory history) {
        if (history == null) {
            return;
        }
        if (ctx.getUserId() == null || ctx.getUserId() == 0L) {
            ctx.setUserId(history.getUserId());
        }
        if (StringUtils.isBlank(ctx.getHumanCode())) {
            ctx.setHumanCode(history.getHumanCode());
        }
        if (ctx.getRoleType() == null) {
            ctx.setRoleType(history.getRoleType());
        }
        if (ctx.getSystemId() == null) {
            ctx.setSystemId(history.getSystemId());
        }
        if (StringUtils.isBlank(ctx.getConversationId())) {
            ctx.setConversationId(history.getConversationId());
        }
        if (StringUtils.isBlank(ctx.getChannelSource()) && history.getRoleType() != null) {
            ctx.setChannelSource(ResolvedChannelSupport.resolveChannelSource(history.getRoleType().byteValue()));
        }
    }

    private static void applyToken(ReplyTimingContext ctx, ChatMessageToken token) {
        if (token == null) {
            return;
        }
        if (StringUtils.isBlank(ctx.getChannelSource()) && StringUtils.isNotBlank(token.getChannelSource())) {
            ctx.setChannelSource(token.getChannelSource().trim());
        }
        if (StringUtils.isBlank(ctx.getChannelName()) && StringUtils.isNotBlank(token.getModelName())) {
            ctx.setChannelName(token.getModelName().trim());
        }
        if (ctx.getRoleType() == null && token.getRoleType() != null) {
            ctx.setRoleType(token.getRoleType());
            if (StringUtils.isBlank(ctx.getChannelSource())) {
                ctx.setChannelSource(ResolvedChannelSupport.resolveChannelSource(token.getRoleType().byteValue()));
            }
        }
    }
}
