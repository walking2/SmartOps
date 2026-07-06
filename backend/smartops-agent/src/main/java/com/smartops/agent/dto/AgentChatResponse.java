package com.smartops.agent.dto;

import com.smartops.agent.knowledge.dto.KnowledgeSourceDTO;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Agent 对话接口响应体，承载智能体的最终回答、澄清确认信息及知识来源
 * （Agent 同步对话链路的出口结构）。
 */
@Data

@NoArgsConstructor
public class AgentChatResponse {

    /**
     * 最终返回给用户的自然语言答案
     */
    private String answer;
    /**
     * 对话 ID。
     */
    private String conversationId;

    /** 是否需要用户澄清确认（如菜品名称存在多个候选时为 true） */
    private boolean needClarification;

    /** 需要澄清时的候选菜品列表，供用户选择确认 */
    private List<VegetableAliasDTO> candidates = new ArrayList<>();

    /** Knowledge sources used by this answer; empty for non-knowledge answers. */
    private List<KnowledgeSourceDTO> sources = new ArrayList<>();
}
