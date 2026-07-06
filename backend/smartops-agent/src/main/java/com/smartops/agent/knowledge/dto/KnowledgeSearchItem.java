package com.smartops.agent.knowledge.dto;

import lombok.Data;

/**
 * 知识库命中的文档分块及来源信息。
 * 知识库检索链路的明细项，作为 KnowledgeSearchResult 的 items 元素返回。
 */
@Data
public class KnowledgeSearchItem {
    /** Citation label assigned by the backend, for example source 1. */
    private String reference;
    /** 所属文档 ID */
    private Long documentId;
    /** 所属文档版本 ID */
    private Long versionId;
    /** 分块 ID */
    private Long chunkId;
    /** 文档标题 */
    private String title;
    /** 分块标题（文档内的小节标题） */
    private String chunkTitle;
    /** 分块正文内容 */
    private String content;
    /** 文档类型（如制度、流程、手册等分类标识） */
    private String docType;
    /** 所属部门 */
    private String department;
    /** 文档版本号 */
    private String version;
    /** 内容在原文档中的页码 */
    private Integer sourcePage;
    /** 内容在原文档中的章节 */
    private String sourceSection;
    /** 关键词相关度分数 */
    private Integer relevanceScore;
    /** Qdrant 返回的语义相似度。 */
    private Double semanticScore;
    /** 关键词分数和语义分数加权后的最终排序分。 */
    private Double hybridScore;
    /** KEYWORD、VECTOR 或 HYBRID。 */
    private String retrievalSource;
}
