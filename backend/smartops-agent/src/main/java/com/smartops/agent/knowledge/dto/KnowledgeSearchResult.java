package com.smartops.agent.knowledge.dto;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * query_knowledge_base 工具的统一返回结果。
 * 知识库检索链路的响应体，携带命中的分块内容和可追溯的来源列表。
 */
@Data
public class KnowledgeSearchResult {
    /** 本次检索的实际生效条件（如关键词、文档类型、部门等） */
    private Map<String, Object> queryCondition = new LinkedHashMap<>();
    /** 汇总统计信息（如命中数量、检索方式等） */
    private Map<String, Object> summary = new LinkedHashMap<>();
    /** 命中的文档分块列表，按相关度排序 */
    private List<KnowledgeSearchItem> items = List.of();
    /** 本次检索对应的可引用来源列表，供大模型按编号引用 */
    private List<KnowledgeSourceDTO> sources = List.of();
    /** 给大模型/用户的建议或提示信息 */
    private String suggestion;
}
