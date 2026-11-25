package com.rawchen.blog.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 线程池配置
 *
 * <p>Spring Boot 默认的 {@code applicationTaskExecutor} 队列容量为 {@code Integer.MAX_VALUE}，
 * 一旦异步任务（例如邮件通知）因为下游不可用而被阻塞，任务会在队列里无限堆积，
 * 每个任务还持有实体对象，最终把堆内存撑爆。这里统一改成有界队列 + 明确的拒绝策略。
 *
 * @author RawChen
 */
@Slf4j
@Configuration
public class AsyncConfig implements AsyncConfigurer {

    /**
     * 通用异步线程池（供 {@code @Async} 使用），主要服务于邮件通知等非关键路径。
     *
     * <p>bean 名称同时声明为 {@code applicationTaskExecutor} 和 {@code taskExecutor}，
     * 前者兼容 Spring Boot 自动配置的命名习惯，后者是 Spring 约定的默认执行器名称。
     */
    @Bean(name = {"applicationTaskExecutor", "taskExecutor"})
    @Primary
    public ThreadPoolTaskExecutor applicationTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(200);
        executor.setKeepAliveSeconds(60);
        executor.setAllowCoreThreadTimeOut(true);
        executor.setThreadNamePrefix("blog-async-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        // 通知类任务不允许阻塞调用方线程，队列满时直接丢弃并告警，避免无限堆积
        executor.setRejectedExecutionHandler((r, threadPool) ->
                log.warn("异步任务队列已满，丢弃任务: {}", r));
        return executor;
    }

    /**
     * 手动触发定时任务使用的线程池。
     *
     * <p>这里刻意使用 {@link ThreadPoolExecutor} 而不是 {@link ThreadPoolTaskExecutor}：
     * 后者同时是 Spring 的 {@code TaskExecutor} 类型，若容器中存在两个同类型 Bean，
     * {@code @Async} 解析默认执行器时会因为类型歧义而出错。用 JDK 原生类型可以彻底避开这个问题。
     */
    @Bean(name = "taskJobExecutor", destroyMethod = "shutdown")
    public ThreadPoolExecutor taskJobExecutor() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                2, 4, 120L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(50),
                new ThreadFactory() {
                    private final AtomicInteger counter = new AtomicInteger(1);

                    @Override
                    public Thread newThread(Runnable r) {
                        Thread thread = new Thread(r, "blog-task-" + counter.getAndIncrement());
                        thread.setDaemon(true);
                        return thread;
                    }
                },
                // 队列满时直接拒绝，由调用方返回明确的错误提示
                new ThreadPoolExecutor.AbortPolicy());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    @Override
    public Executor getAsyncExecutor() {
        return applicationTaskExecutor();
    }
}
