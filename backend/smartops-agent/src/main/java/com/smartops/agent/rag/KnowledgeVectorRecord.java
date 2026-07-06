package com.smartops.agent.rag;

import lombok.Data;

/**
 * 用于建立索引和执行向量召回的知识分块记录。
 */
@Data
public class KnowledgeVectorRecord {
    /** 所属知识文档 ID。 */
    private Long documentId;
    /** 所属文档版本 ID。 */
    private Long versionId;
    /** 分块 ID，同时作为 Qdrant point ID。 */
    private Long chunkId;
    /** 文档标题。 */
    private String title;
    /** 分块标题。 */
    private String chunkTitle;
    /** 分块正文，Embedding 的输入文本。 */
    private String content;
    /** 文档类型，召回时可作为过滤条件。 */
    private String docType;
    /** 所属部门，召回时可作为过滤条件。 */
    private String department;
    /** 文档版本号。 */
    private String version;
    /** 内容来源页码。 */
    private Integer sourcePage;
    /** 内容来源章节。 */
    private String sourceSection;
}
