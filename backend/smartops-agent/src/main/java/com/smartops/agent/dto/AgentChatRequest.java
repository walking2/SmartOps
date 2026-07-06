package com.smartops.agent.dto;

import lombok.Data;

/**
 * Agent 对话接口请求体，用户向智能体提问时提交（Agent 同步/流式对话链路的入口参数）。
 */
@Data
public class AgentChatRequest {
    /** 对话 ID，为空时由后端新建会话；多轮对话时携带以延续上下文 */
    private String conversationId;

    /**
     * 用户输入的自然语言问题
     */
    private String message;
}
