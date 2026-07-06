package com.smartops.agent.dto;

import lombok.Data;

import java.util.Map;

/**
 * 工具执行请求体（中间结构），Agent 决定调用某个业务工具时组装，
 * 传给 AgentToolExecuteService 统一执行并记录调用日志。
 */
@Data
public class AgentToolExecuteRequest {
    /** 一次工具调用的链路 ID；为空时由日志服务生成。 */
    private String traceId;
    /** 所属流式 run 编号（续跑复用工具结果用；同步链路为空）。 */
    private String runId;
    /** 大模型 tool_call_id（续跑时与工具计划精确匹配的复用键；同步链路为空）。 */
    private String toolCallId;
    /** 对应 Agent 对话中的 conversationId。 */
    private String conversationId;
    /** 当前登录用户；RBAC 未接入时为空并按匿名系统用户记录。 */
    private Long userId;
    /** 触发本次工具调用的用户原始问题。 */
    private String userQuestion;

    /**
     * 工具名称
     */
    private String toolName;

    /**
     * 工具参数
     */
    private Map<String, Object> params;
}
