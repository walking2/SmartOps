package com.smartops.agent.agent;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent 工具注册中心。
 *
 * 作用：
 * 启动时收集 Spring 容器中所有 AgentToolExecutor Bean，
 * 以工具名为键建立索引；AgentChatService 从这里获取全部工具定义
 * 传给大模型，并在收到 tool_calls 后按名称查找执行器。
 */
@Component
public class AgentToolRegistry {

    /** 工具名 -> 工具执行器 的索引表。 */
    private final Map<String, AgentToolExecutor> toolExecutorMap = new HashMap<>();

    /**
     * 构造时由 Spring 注入容器中全部工具 Bean，并按工具名建立索引。
     *
     * @param executors 系统中所有实现了 AgentToolExecutor 的工具 Bean
     */
    public AgentToolRegistry(List<AgentToolExecutor> executors) {
        for (AgentToolExecutor executor : executors) {
            toolExecutorMap.put(executor.getToolName(), executor);
        }
    }

    /**
     * 获取所有工具定义
     *
     * @return 当前系统可用的全部工具定义列表，用于传给大模型
     */
    public List<AgentToolDefinition> getAvailableTools() {
        return toolExecutorMap.values()
                .stream()
                .map(AgentToolExecutor::getDefinition)
                .toList();
    }

    /**
     * 根据工具名获取执行器
     *
     * @param toolName 工具名称
     * @return 对应的工具执行器，不存在时返回 null
     */
    public AgentToolExecutor getExecutor(String toolName) {
        return toolExecutorMap.get(toolName);
    }

    /**
     * 判断工具是否存在
     *
     * @param toolName 工具名称
     * @return true 表示该工具已注册
     */
    public boolean exists(String toolName) {
        return toolExecutorMap.containsKey(toolName);
    }
}