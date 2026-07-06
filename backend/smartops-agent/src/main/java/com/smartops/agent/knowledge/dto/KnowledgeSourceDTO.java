package com.smartops.agent.knowledge.dto;

import lombok.Data;

/**
 * 知识库回答的可追溯来源。
 * reference 由后端生成，大模型只能引用该编号，不能自行编造来源。
 */
@Data
public class KnowledgeSourceDTO {
    /** 展示给大模型和前端的引用编号，例如“来源1”。 */
    private String reference;
    /** 来源文档 ID */
    private Long documentId;
    /** 来源文档版本 ID */
    private Long versionId;
    /** 来源分块 ID */
    private Long chunkId;
    /** 来源文档标题 */
    private String title;
    /** 来源文档版本号 */
    private String version;
    /** 来源章节 */
    private String section;
    /** 来源页码 */
    private Integer page;
}
