package com.nxin.chatbot.common.config;

import com.nxin.chatbot.conversation.support.WebhookTraceSupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 线程池配置类
 *
 * @author sunlingjun
 * @date 2021/08/03 09:51
 **/
@Configuration
@Slf4j
public class ExecutorConfig {

    @Value("${chatbot.async.core-pool-size:100}")
    private int corePoolSize;

    @Value("${chatbot.async.max-pool-size:500}")
    private int maxPoolSize;

    @Value("${chatbot.async.queue-capacity:99999}")
    private int queueCapacity;

    @Value("${chatbot.async.keep-alive-seconds:60}")
    private int keepAliveSeconds;

    @Value("${chatbot.async.thread-name-prefix:async-service-}")
    private String threadNamePrefix;

    @Value("${chatbot.async.allow-core-thread-timeout:false}")
    private boolean allowCoreThreadTimeout;

    private final ThreadPoolExecutor.CallerRunsPolicy callerRunsPolicy = new ThreadPoolExecutor.CallerRunsPolicy();

    @Bean("asyncServiceExecutor")
    public Executor asyncServiceExecutor(WebhookTraceSupport webhookTraceSupport) {
        log.info("start asyncServiceExecutor");
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        //配置核心线程数
        executor.setCorePoolSize(corePoolSize);
        //配置最大线程数
        executor.setMaxPoolSize(maxPoolSize);
        //配置队列大小
        executor.setQueueCapacity(queueCapacity);
        //配置线程空闲存活时间（秒）
        executor.setKeepAliveSeconds(keepAliveSeconds);
        //配置线程池中的线程的名称前缀
        executor.setThreadNamePrefix(threadNamePrefix);
        //允许核心线程超时
        executor.setAllowCoreThreadTimeOut(allowCoreThreadTimeout);
        executor.setTaskDecorator(webhookTraceSupport::decorate);

        // 默认拒绝策略：CallerRuns，并打印当前线程池状态
        executor.setRejectedExecutionHandler((runnable, threadPoolExecutor) -> {
            log.warn("asyncServiceExecutor reject task, fallback CallerRuns. poolSize={}, activeCount={}, corePoolSize={}, maxPoolSize={}, queueSize={}, queueRemainingCapacity={}, taskCount={}, completedTaskCount={}, isShutdown={}",
                    threadPoolExecutor.getPoolSize(),
                    threadPoolExecutor.getActiveCount(),
                    threadPoolExecutor.getCorePoolSize(),
                    threadPoolExecutor.getMaximumPoolSize(),
                    threadPoolExecutor.getQueue().size(),
                    threadPoolExecutor.getQueue().remainingCapacity(),
                    threadPoolExecutor.getTaskCount(),
                    threadPoolExecutor.getCompletedTaskCount(),
                    threadPoolExecutor.isShutdown());
            callerRunsPolicy.rejectedExecution(runnable, threadPoolExecutor);
        });
        //执行初始化
        executor.initialize();
        return executor;
    }

    public static void main(String[] args) {
        // @Configuration注解的spring容器加载方式，用AnnotationConfigApplicationContext替换ClassPathXmlApplicationContext
        ApplicationContext context = new AnnotationConfigApplicationContext(ExecutorConfig.class);

        // 如果加载spring-context.xml文件：
        // ApplicationContext context = new ClassPathXmlApplicationContext("spring-context.xml");

        //获取bean
        Executor executorConfig = (Executor) context.getBean("asyncServiceExecutor");

        log.info("{}", executorConfig);
    }
}
