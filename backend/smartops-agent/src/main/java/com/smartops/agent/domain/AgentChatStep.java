package com.smartops.agent.domain;

import lombok.Data;

/**
 * 流式对话步骤事件实体，对应数据库表 agent_chat_step。
 * 记录一次流式对话（run）中产生的每个步骤事件，用于前端增量拉取执行进度。
 */
@Data
public class AgentChatStep {
    /** 事件主键 ID（自增，同时作为流式事件游标） */
    private Long id;
    /** 一次流式对话运行的唯一编号 */
    private String runId;
    /** 所属会话唯一编号 */
    private String sessionId;
    /** 发起对话的用户 ID */
    private Long userId;
    /** 逻辑步骤 ID */
    private String stepId;
    /** 流式事件类型 */
    private String eventType;
    /** 逻辑步骤类型 */
    private String stepType;
    /** 步骤标题 */
    private String title;
    /** 步骤状态：RUNNING/SUCCESS/FAILED/WAITING_USER/CANCELLED */
    private String status;
    /** 面向用户展示的步骤摘要 */
    private String message;
    /** 步骤耗时（毫秒） */
    private Integer costTimeMs;
    /** 结构化事件负载（JSON 字符串） */
    private String payloadJson;
}
