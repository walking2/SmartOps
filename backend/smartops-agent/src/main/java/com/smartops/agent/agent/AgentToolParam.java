package com.smartops.agent.agent;

import lombok.Data;

/**
 * Agent 工具参数定义。
 *
 * 作用：
 * 描述工具的单个入参（名称、类型、是否必填、说明），
 * 作为 AgentToolDefinition 的组成部分，最终会转换成
 * DeepSeek Function Call 的 JSON Schema 参数契约。
 */
@Data
public class AgentToolParam {

    /**
     * 参数名称
     */
    private String name;

    /**
     * 参数类型：string / number / boolean / object
     */
    private String type;

    /**
     * 是否必填
     */
    private Boolean required;

    /**
     * 参数说明
     */
    private String description;
}