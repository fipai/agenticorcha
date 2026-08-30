package com.nxin.chatbot.common.monitor;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * asyncServiceExecutor 线程池健康监控：定期记录池状态并按阈值告警。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "chatbot.monitor.async-executor.enabled", havingValue = "true", matchIfMissing = false)
public class AsyncServiceExecutorMonitor {

    private final ThreadPoolTaskExecutor asyncServiceExecutor;

    @Value("${chatbot.monitor.async-executor.queue-warn-ratio:0.80}")
    private double queueWarnRatio;

    @Value("${chatbot.monitor.async-executor.active-warn-ratio:0.90}")
    private double activeWarnRatio;

    private final LongAdder rejectCounter = new LongAdder();
    private final AtomicLong lastRejectCount = new AtomicLong(0L);

    public AsyncServiceExecutorMonitor(@Qualifier("asyncServiceExecutor") ThreadPoolTaskExecutor asyncServiceExecutor) {
        this.asyncServiceExecutor = asyncServiceExecutor;
    }

    @PostConstruct
    public void installRejectedCounter() {
        ThreadPoolExecutor executor = getExecutorOrNull();
        if (executor == null) {
            log.warn("[async-executor-monitor] threadPoolExecutor is null, skip rejected handler install");
            return;
        }
        RejectedExecutionHandler original = executor.getRejectedExecutionHandler();
        if (original instanceof CountingRejectedExecutionHandler) {
            return;
        }
        executor.setRejectedExecutionHandler(new CountingRejectedExecutionHandler(original, rejectCounter));
        log.info("[async-executor-monitor] rejected handler installed, delegate={}", original.getClass().getSimpleName());
    }

    @Scheduled(fixedDelayString = "${chatbot.monitor.async-executor.log-interval-ms:30000}")
    public void report() {
        ThreadPoolExecutor executor = getExecutorOrNull();
        if (executor == null) {
            log.warn("[async-executor-monitor] threadPoolExecutor is null, skip report");
            return;
        }

        int active = executor.getActiveCount();
        int poolSize = executor.getPoolSize();
        int maxPoolSize = executor.getMaximumPoolSize();
        long completed = executor.getCompletedTaskCount();
        int queueSize = executor.getQueue().size();
        int queueRemaining = executor.getQueue().remainingCapacity();
        int queueCapacity = safeAdd(queueSize, queueRemaining);
        double queueUsageRatio = ratio(queueSize, queueCapacity);
        double activeRatio = ratio(active, poolSize);

        long rejectCount = rejectCounter.sum();
        long rejectDelta = rejectCount - lastRejectCount.getAndSet(rejectCount);

        boolean queueWarn = queueCapacity > 0 && queueUsageRatio >= queueWarnRatio;
        boolean activeWarn = poolSize > 0 && activeRatio >= activeWarnRatio;

        String message = "[async-executor-monitor] active={}, poolSize={}, maxPoolSize={}, queueSize={}, queueCapacity={}, completed={}, rejectCount={}, rejectDelta={}, queueUsageRatio={}, activeRatio={}";
        if (queueWarn || activeWarn) {
            log.warn(message,
                    active,
                    poolSize,
                    maxPoolSize,
                    queueSize,
                    queueCapacity,
                    completed,
                    rejectCount,
                    rejectDelta,
                    formatRatio(queueUsageRatio),
                    formatRatio(activeRatio));
        } else {
            log.info(message,
                    active,
                    poolSize,
                    maxPoolSize,
                    queueSize,
                    queueCapacity,
                    completed,
                    rejectCount,
                    rejectDelta,
                    formatRatio(queueUsageRatio),
                    formatRatio(activeRatio));
        }
    }

    private static int safeAdd(int left, int right) {
        long sum = (long) left + (long) right;
        return sum > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) sum;
    }

    private static double ratio(int numerator, int denominator) {
        if (denominator <= 0) {
            return 0D;
        }
        return (double) numerator / (double) denominator;
    }

    private static String formatRatio(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private ThreadPoolExecutor getExecutorOrNull() {
        try {
            return asyncServiceExecutor.getThreadPoolExecutor();
        } catch (IllegalStateException ex) {
            return null;
        }
    }

    private static class CountingRejectedExecutionHandler implements RejectedExecutionHandler {
        private final RejectedExecutionHandler delegate;
        private final LongAdder counter;

        private CountingRejectedExecutionHandler(RejectedExecutionHandler delegate, LongAdder counter) {
            this.delegate = delegate;
            this.counter = counter;
        }

        @Override
        public void rejectedExecution(Runnable r, ThreadPoolExecutor executor) {
            counter.increment();
            delegate.rejectedExecution(r, executor);
        }
    }
}
