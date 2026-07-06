package com.smartops.agent.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.security.task.DelegatingSecurityContextAsyncTaskExecutor;

/**
 * 异步执行配置。
 *
 * 为 Agent 流式对话等长耗时任务提供专用的异步执行器，
 * 保证异步线程中仍能读取当前登录用户的安全上下文。
 */
@Configuration
public class AsyncExecutionConfig {

    /**
     * Agent 流式输出专用异步执行器。
     *
     * @return 携带安全上下文的虚拟线程执行器
     */
    @Bean
    AsyncTaskExecutor agentStreamTaskExecutor() {
        // 使用 Java 21 虚拟线程，适合大量 IO 阻塞型的流式推送任务
        SimpleAsyncTaskExecutor delegate = new SimpleAsyncTaskExecutor("agent-stream-");
        delegate.setVirtualThreads(true);
        // 包装后异步任务可继承调用线程的 SecurityContext，
        // 否则 CurrentUserService 在异步线程中会拿不到登录用户
        return new DelegatingSecurityContextAsyncTaskExecutor(delegate);
    }
}
