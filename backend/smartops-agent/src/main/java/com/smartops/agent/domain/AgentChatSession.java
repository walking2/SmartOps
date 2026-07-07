package com.smartops.agent.domain;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Agent 对话会话实体，对应数据库表 agent_chat_session。
 * 一个会话由 sessionId 唯一标识，可包含多条对话消息。
 */
@Data
public class AgentChatSession {
    /** 会话主键 ID（自增） */
    private Long id;
    /** 会话唯一编号 */
    private String sessionId;
    /** 会话所属用户 ID */
    private Long userId;
    /** 会话标题 */
    private String title;
    /** 业务场景：GENERAL/RAG/TOOL/MIXED */
    private String businessScene;
    /** 会话状态：ACTIVE/CLOSED/DELETED */
    private String status;
    /** 最后一条消息时间（会话列表按此倒序） */
    private LocalDateTime lastMessageTime;
    /** 会话创建时间 */
    private LocalDateTime createTime;
}
