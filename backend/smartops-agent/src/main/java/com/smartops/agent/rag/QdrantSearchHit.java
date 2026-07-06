package com.smartops.agent.rag;

import lombok.Data;

import java.util.Map;

/** Qdrant 返回的向量召回结果。 */
@Data
public class QdrantSearchHit {
    /** point ID，写入时使用 chunkId。 */
    private String id;
    /** 余弦相似度得分，越大越相似。 */
    private double score;
    /** 写入时携带的业务字段（标题、内容、文档类型等）。 */
    private Map<String, Object> payload;
}
