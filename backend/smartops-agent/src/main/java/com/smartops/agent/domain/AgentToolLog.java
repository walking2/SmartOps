package com.smartops.agent.domain;

import lombok.Data;

/**
 * Agent 工具调用日志，对应数据库表 agent_tool_log。
 * 一次工具调用只生成一条记录，执行结束后更新最终状态。
 */
@Data
public class AgentToolLog {
    /** 日志主键 ID（自增） */
    private Long id;
    /** 链路追踪 ID */
    private String traceId;
    /** 所属流式 run 编号（续跑复用工具结果用；同步链路为空） */
    private String runId;
    /** 大模型 tool_call_id（续跑复用匹配键；同步链路为空） */
    private String toolCallId;
    /** 所属会话唯一编号 */
    private String sessionId;
    /** 关联的对话消息 ID */
    private Long messageId;
    /** 发起调用的用户 ID */
    private Long userId;
    /** 用户原始问题 */
    private String userQuestion;
    /** 工具名称 */
    private String toolName;
    /** 工具类型：QUERY/WRITE_DRAFT/WRITE_CONFIRM */
    private String toolType;
    /** 调用该工具所需的权限码 */
    private String permissionCode;
    /** 是否通过权限校验 */
    private Boolean permissionPassed;
    /** 大模型提取的原始参数（JSON 字符串） */
    private String requestParams;
    /** 后端标准化后的参数（JSON 字符串） */
    private String normalizedParams;
    /** 执行状态：PENDING/SUCCESS/NEED_CLARIFICATION/FAILED/DENIED */
    private String executeStatus;
    /** 执行结果摘要 */
    private String resultSummary;
    /** 结构化结果（JSON 字符串） */
    private String resultJson;
    /** 结果对象类型全名（续跑时按白名单还原为原始 DTO） */
    private String resultType;
    /** 执行失败时的错误信息 */
    private String errorMessage;
    /** 调用耗时（毫秒） */
    private Integer costTimeMs;
    /** 本次调用使用的模型名称 */
    private String modelName;
}
