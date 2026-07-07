package com.smartops.agent.dto;

import com.smartops.agent.knowledge.dto.KnowledgeSourceDTO;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 历史消息项（响应体）。
 *
 * <p>用于 {@code GET /api/agent/sessions/{sessionId}/messages} 返回某会话的历史问答，
 * sources 由 service 从消息的 metadata_json 解析（仅 ASSISTANT 的 RAG 消息有值）。</p>
 */
@Data
public class AgentChatMessageDTO {
    /** 消息主键 ID。 */
    private Long id;
    /** 消息角色：USER/ASSISTANT。 */
    private String role;
    /** 消息类型：CHAT/RAG/TOOL/MIXED/CLARIFICATION。 */
    private String messageType;
    /** 消息正文。 */
    private String content;
    /** 知识来源（从 metadata_json 解析，无则为空列表）。 */
    private List<KnowledgeSourceDTO> sources;
    /** 消息创建时间。 */
    private LocalDateTime createTime;
}
