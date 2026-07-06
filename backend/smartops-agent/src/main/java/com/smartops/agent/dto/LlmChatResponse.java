package com.smartops.agent.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 大模型一次对话调用的解析结果（中间结构），由 LLM 客户端解析 DeepSeek 返回后产出，
 * Agent 据此决定是直接回答还是执行工具调用。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class LlmChatResponse {

    /**
     * 大模型是否决定调用工具
     */
    private Boolean needToolCall;

    /**
     * 如果需要调用工具，这里放工具调用信息
     */
    private List<LlmToolCall> toolCall;

    /**
     * 如果不需要调用工具，这里直接放大模型回答
     */
    private String answer;
}