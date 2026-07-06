package com.smartops.agent.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 大模型返回的单次工具调用信息（中间结构），用于 Agent 工具调用链路：
 * 记录 DeepSeek 规划的工具名称、参数及回传所需的 tool call id。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LlmToolCall {

    /**
     * DeepSeek 返回的 tool call id。
     * 第二次把工具结果回传给 DeepSeek 时需要用。
     */
    private String toolCallId;

    /**
     * 工具名称。
     * 例如：query_current_stock
     */
    private String toolName;

    /**
     * 工具参数。
     * 例如：
     * {
     *   "vegetableName": "西红柿"
     * }
     */
    private Map<String, Object> arguments;
}