package com.smartops.agent.domain;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Agent 流式对话 run 状态机，对应数据库表 agent_chat_run。
 *
 * <p>持久化一次流式执行的生命周期状态、断点阶段与阶段产出，用于错误后续跑
 * 与服务重启恢复。字段靠 map-underscore-to-camel-case 隐式映射，无 resultMap。</p>
 */
@Data
public class AgentChatRun {
    /** 主键 ID（自增）。 */
    private Long id;
    /** 流式 run 唯一编号。 */
    private String runId;
    /** 所属会话唯一编号。 */
    private String sessionId;
    /** 发起用户 ID。 */
    private Long userId;
    /** 本轮用户消息原文（续跑时重建上下文用）。 */
    private String userMessage;
    /** 状态：RUNNING/COMPLETED/FAILED/CANCELLED/WAITING_USER。 */
    private String status;
    /** 当前/断点阶段：ROUTING/TOOL/SUMMARY/ANSWER/CLARIFY_RESUME。 */
    private String phase;
    /** 意图识别产出的工具调用计划（List&lt;LlmToolCall&gt; 的 JSON 字符串）。 */
    private String toolPlanJson;
    /** 总结阶段产出的最终回答（ANSWER 断点续跑用）。 */
    private String finalAnswer;
    /** 失败错误码（ErrorCode 枚举名）。 */
    private String errorCode;
    /** 失败原因（安全文案）。 */
    private String errorMessage;
    /** 失败后是否可续跑。 */
    private Boolean resumable;
    /** 累计执行次数（首跑=1，每次续跑 +1）。 */
    private Integer attempt;
    /** 进入终态的时间（续跑时效窗口判断基准）。 */
    private LocalDateTime finishTime;
    /** 创建时间。 */
    private LocalDateTime createTime;
    /** 更新时间。 */
    private LocalDateTime updateTime;
}
