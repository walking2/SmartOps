package com.smartops.agent.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 会话列表项（响应体）。
 *
 * <p>用于 {@code GET /api/agent/sessions} 返回当前用户的历史会话摘要，
 * 只暴露展示所需字段，不含 userId。</p>
 */
@Data
public class AgentSessionSummaryDTO {
    /** 会话唯一编号（前端切换会话的标识）。 */
    private String sessionId;
    /** 会话标题（取首条用户消息的前若干字）。 */
    private String title;
    /** 业务场景：GENERAL/RAG/TOOL/MIXED。 */
    private String businessScene;
    /** 会话状态：ACTIVE/CLOSED。 */
    private String status;
    /** 最后一条消息时间（列表按此倒序）。 */
    private LocalDateTime lastMessageTime;
    /** 会话创建时间。 */
    private LocalDateTime createTime;
}
