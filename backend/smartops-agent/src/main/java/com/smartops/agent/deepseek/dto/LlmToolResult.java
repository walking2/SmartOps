package com.smartops.agent.deepseek.dto;


import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工具执行结果。
 *
 * 作用：
 * 1. 保存某一次工具调用对应的 tool_call_id。
 * 2. 保存工具名称。
 * 3. 保存工具真实执行后的返回结果。
 *
 * 为什么需要这个类？
 * 因为多工具调用时，可能一次用户问题会触发多个工具。
 * 例如：
 * 用户问：“查一下西红柿库存，再查一下今天采购情况”
 *
 * 大模型可能返回两个工具调用：
 * 1. query_current_stock
 * 2. query_purchase_summary
 *
 * 后端执行完后，需要把两个工具结果都交回给大模型总结。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LlmToolResult {

    /**
     * 对应 LlmToolCall 里的 toolCallId。
     */
    private String toolCallId;

    /**
     * 工具名称。
     */
    private String toolName;

    /**
     * 工具执行结果。
     */
    private Object result;
}