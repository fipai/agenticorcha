package com.nxin.chatbot.llm.support;

public final class ReplyTimingMetrics {

    private final long firstResponseMs;
    private final int preChannelMs;
    private final int firstWaitMs;
    private final int lastWaitMs;
    private final int firstWaitTotalMs;
    private final int totalMs;
    private final boolean noFirst;

    private ReplyTimingMetrics(long firstResponseMs, int preChannelMs, int firstWaitMs,
                               int lastWaitMs, int firstWaitTotalMs, int totalMs, boolean noFirst) {
        this.firstResponseMs = firstResponseMs;
        this.preChannelMs = preChannelMs;
        this.firstWaitMs = firstWaitMs;
        this.lastWaitMs = lastWaitMs;
        this.firstWaitTotalMs = firstWaitTotalMs;
        this.totalMs = totalMs;
        this.noFirst = noFirst;
    }

    public static ReplyTimingMetrics compute(ReplyTimingContext ctx, long finishMs, int timingStatus) {
        long ingressMs = ctx.getControllerEntryMs();
        long firstMs = ctx.isFirstResponseRecorded() ? ctx.getFirstResponseMs() : finishMs;
        boolean noFirst = !ctx.isFirstResponseRecorded();
        long channelStart = ctx.isChannelStarted() ? ctx.getChannelStartMs() : ingressMs;
        int preChannel = ctx.isChannelStarted()
                ? safeInt(ctx.getChannelStartMs() - ingressMs)
                : safeInt(finishMs - ingressMs);
        int firstWait = ctx.isChannelStarted()
                ? safeInt(firstMs - channelStart)
                : 0;
        int lastWait = safeInt(finishMs - firstMs);
        int firstWaitTotal = safeInt(firstMs - ingressMs);
        int total = safeInt(finishMs - ingressMs);
        return new ReplyTimingMetrics(firstMs, preChannel, firstWait, lastWait, firstWaitTotal, total, noFirst);
    }

    public int resolvedStatus(int requested) {
        if (requested == ReplyTimingStatus.SUCCESS && noFirst) {
            return ReplyTimingStatus.NO_FIRST_RESPONSE;
        }
        return requested;
    }

    public long firstResponseMs() {
        return firstResponseMs;
    }

    public int preChannelMs() {
        return preChannelMs;
    }

    public int firstWaitMs() {
        return firstWaitMs;
    }

    public int lastWaitMs() {
        return lastWaitMs;
    }

    public int firstWaitTotalMs() {
        return firstWaitTotalMs;
    }

    public int totalMs() {
        return totalMs;
    }

    public boolean noFirst() {
        return noFirst;
    }

    public static int safeInt(long value) {
        return (int) Math.max(0L, Math.min(value, Integer.MAX_VALUE));
    }
}
