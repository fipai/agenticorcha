package com.nxin.chatbot.llm.support;

import java.io.Serial;
import java.io.Serializable;
import lombok.Data;

/**
 * 单次问答耗时 Redis 快照（不含 WebhookVo，便于跨实例共享）。
 */
@Data
public class ReplyTimingContextSnapshot implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String questionId;
    private String conversationId;
    private Long userId;
    private String humanCode;
    private Integer systemId;
    private Integer roleType;
    private String entryPoint;
    private String messageChannel;
    private String channelName;
    private String channelSource;
    private String channelImpl;
    private Long resolvedBotId;
    private long controllerEntryMs;
    private long channelStartMs;
    private boolean channelStarted;
    private boolean firstResponseRecorded;
    private long firstResponseMs;
    private String firstEvent;
    private boolean finished;

    public static ReplyTimingContextSnapshot from(ReplyTimingContext ctx) {
        ReplyTimingContextSnapshot snap = new ReplyTimingContextSnapshot();
        snap.setQuestionId(ctx.getQuestionId());
        snap.setConversationId(ctx.getConversationId());
        snap.setUserId(ctx.getUserId());
        snap.setHumanCode(ctx.getHumanCode());
        snap.setSystemId(ctx.getSystemId());
        snap.setRoleType(ctx.getRoleType());
        snap.setEntryPoint(ctx.getEntryPoint());
        snap.setMessageChannel(ctx.getMessageChannel());
        snap.setChannelName(ctx.getChannelName());
        snap.setChannelSource(ctx.getChannelSource());
        snap.setChannelImpl(ctx.getChannelImpl());
        snap.setResolvedBotId(ctx.getResolvedBotId());
        snap.setControllerEntryMs(ctx.getControllerEntryMs());
        snap.setChannelStartMs(ctx.getChannelStartMs());
        snap.setChannelStarted(ctx.isChannelStarted());
        snap.setFirstResponseRecorded(ctx.isFirstResponseRecorded());
        snap.setFirstResponseMs(ctx.getFirstResponseMs());
        snap.setFirstEvent(ctx.getFirstEvent());
        snap.setFinished(ctx.isFinished());
        return snap;
    }

    public ReplyTimingContext toContext() {
        ReplyTimingContext ctx = new ReplyTimingContext(questionId);
        ctx.setConversationId(conversationId);
        ctx.setUserId(userId);
        ctx.setHumanCode(humanCode);
        ctx.setSystemId(systemId);
        ctx.setRoleType(roleType);
        ctx.setEntryPoint(entryPoint);
        ctx.setMessageChannel(messageChannel);
        ctx.setChannelName(channelName);
        ctx.setChannelSource(channelSource);
        ctx.setChannelImpl(channelImpl);
        ctx.setResolvedBotId(resolvedBotId);
        ctx.setControllerEntryMs(controllerEntryMs);
        ctx.setChannelStartMs(channelStartMs);
        ctx.setChannelStarted(channelStarted);
        ctx.setFirstResponseRecorded(firstResponseRecorded);
        ctx.setFirstResponseMs(firstResponseMs);
        ctx.setFirstEvent(firstEvent);
        ctx.setFinished(finished);
        return ctx;
    }
}
