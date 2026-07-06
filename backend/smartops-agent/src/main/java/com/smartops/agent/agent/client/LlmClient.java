package com.smartops.agent.agent.client;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.deepseek.dto.LlmToolResult;
import com.smartops.agent.dto.ConversationMessage;
import com.smartops.agent.dto.LlmChatResponse;
import com.smartops.agent.dto.LlmToolCall;

import java.util.List;

/**
 * 大模型客户端接口。
 *
 * 作用：
 * 封装 Agent 链路中与大模型（当前实现为 DeepSeekLlmClient）的两阶段交互：
 * 第一次带工具定义调用，让模型决定是否触发 Function Call；
 * 第二次把后端工具执行结果交回模型，生成最终自然语言回答。
 */
public interface LlmClient {

    /**
     * 第一次调用大模型。
     *
     * 作用：
     * 让大模型根据用户问题和工具定义，判断是否需要调用工具。
     *
     * @param userMessage 用户自然语言问题
     * @param tools 当前系统可用工具列表
     * @return 大模型响应，可能包含 tool_calls
     */
    LlmChatResponse chatWithTools(String userMessage, List<AgentToolDefinition> tools);

    /**
     * 带多轮对话历史的第一次调用。
     * 默认实现忽略历史直接退化为无历史版本，兼容旧实现类。
     *
     * @param userMessage 用户自然语言问题
     * @param history 当前会话的历史消息列表
     * @param tools 当前系统可用工具列表
     * @return 大模型响应，可能包含 tool_calls
     */
    default LlmChatResponse chatWithTools(String userMessage, List<ConversationMessage> history,
                                          List<AgentToolDefinition> tools) {
        return chatWithTools(userMessage, tools);
    }

    /**
     * 第二次调用大模型。
     *
     * 作用：
     * 工具执行完成后，把工具结果交给大模型，让它生成最终自然语言回答。
     *
     * @param userMessage 用户原始问题
     * @param toolCalls 大模型第一次返回的工具调用列表
     * @param toolResults 后端执行工具后的结果列表
     * @return 最终自然语言回答
     */
    String summarizeToolResult(String userMessage, List<LlmToolCall> toolCalls, List<LlmToolResult> toolResults);

    /**
     * 带多轮对话历史的第二次调用。
     * 默认实现忽略历史直接退化为无历史版本，兼容旧实现类。
     *
     * @param userMessage 用户原始问题
     * @param history 当前会话的历史消息列表
     * @param toolCalls 大模型第一次返回的工具调用列表
     * @param toolResults 后端执行工具后的结果列表
     * @return 最终自然语言回答
     */
    default String summarizeToolResult(String userMessage, List<ConversationMessage> history,
                                       List<LlmToolCall> toolCalls, List<LlmToolResult> toolResults) {
        return summarizeToolResult(userMessage, toolCalls, toolResults);
    }
}