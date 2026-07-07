package com.smartops.agent.domain;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Agent 对话消息实体，对应数据库表 agent_chat_message。
 * 记录会话中用户与助手往来的每一条消息。
 */
@Data
public class AgentChatMessage {
    /** 消息主键 ID（自增） */
    private Long id;
    /** 所属会话唯一编号 */
    private String sessionId;
    /** 发送消息的用户 ID */
    private Long userId;
    /** 消息角色：USER/ASSISTANT/SYSTEM/TOOL */
    private String role;
    /** 消息类型：CHAT/RAG/TOOL/MIXED/CLARIFICATION */
    private String messageType;
    /** 消息正文内容 */
    private String content;
    /** 消息扩展信息（JSON 字符串） */
    private String metadataJson;
    /** 生成该消息所用的模型名称 */
    private String modelName;
    /** 消息创建时间 */
    private LocalDateTime createTime;
}
