package com.smartops.agent.knowledge.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 知识库向量索引重建结果。
 * 知识库索引重建链路的响应体，返回本次向量化入库的统计信息。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class KnowledgeIndexResult {
    /** 本次成功建立索引的文档分块数量 */
    private int indexedChunkCount;
    /** 向量维度 */
    private int vectorDimension;
    /** 使用的向量化（Embedding）模型名称 */
    private String embeddingModel;
    /** 向量库（Qdrant）中的集合名称 */
    private String collectionName;
}
