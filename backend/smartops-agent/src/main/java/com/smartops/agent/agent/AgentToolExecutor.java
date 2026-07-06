package com.smartops.agent.agent;

import java.util.Map;

/**
 * Agent 工具执行器接口。
 *
 * 作用：
 * 所有具体业务工具（各 Query*Tool）都实现该接口并注册为 Spring Bean，
 * 启动时被 AgentToolRegistry 统一收集；大模型返回 tool_calls 后，
 * 按工具名找到对应实现并调用 execute 完成真正的业务查询。
 */
public interface AgentToolExecutor {

    /**
     * 工具名称，必须唯一
     *
     * @return 工具名称，作为注册与大模型调用时的唯一标识
     */
    String getToolName();

    /**
     * 工具定义，给大模型看的说明
     *
     * @return 暴露给大模型的工具定义（描述、参数契约、权限等）
     */
    AgentToolDefinition getDefinition();

    /**
     * 执行工具
     *
     * @param params 大模型解析出的工具参数，可能附带 _conversationId 等后端注入的内部参数
     * @return 工具执行结果，后续交给大模型总结成自然语言回答
     */
    Object execute(Map<String, Object> params);
}