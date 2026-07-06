package com.smartops.agent.agent;

import lombok.Data;

import java.util.List;

/**
 * Agent 工具定义。
 *
 * 作用：
 * 描述一个工具暴露给大模型的元信息（名称、描述、类型、权限、参数列表）。
 * 各工具的 getDefinition() 返回该对象，由 AgentToolRegistry 汇总后
 * 转换成 DeepSeek Function Call 的工具声明，供大模型判断何时调用哪个工具。
 */
@Data
public class AgentToolDefinition {

    /**
     * 工具名称，给大模型识别用
     */
    private String toolName;

    /**
     * 工具描述，告诉大模型这个工具什么时候使用
     */
    private String description;

    /**
     * 工具类型：QUERY / WRITE_DRAFT / WRITE_CONFIRM
     */
    private String toolType;

    /**
     * 调用该工具需要的权限码
     */
    private String permissionCode;

    /**
     * 是否危险操作
     */
    private Boolean dangerous;

    /**
     * 参数定义
     */
    private List<AgentToolParam> params;
}