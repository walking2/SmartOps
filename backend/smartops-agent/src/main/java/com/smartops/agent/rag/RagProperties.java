package com.smartops.agent.rag;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * RAG 配置。默认连接本机 Ollama，后续可通过同名前缀配置覆盖。
 */
@Data
@Component
@ConfigurationProperties(prefix = "smartops.rag")
public class RagProperties {
    /** 是否启用 RAG 向量检索链路。 */
    private boolean enabled = true;
    /** Ollama 服务地址。 */
    private String baseUrl = "http://localhost:11434";
    /** Embedding 模型名。 */
    private String embeddingModel = "qwen3-embedding";
    /** Qdrant 向量数据库地址。 */
    private String qdrantUrl = "http://localhost:6333";
    /** Qdrant collection 名称。 */
    private String collectionName = "smartops_kb";
    /** 召回相似度阈值，低于该分数的结果被过滤。 */
    private double scoreThreshold = 0.35D;
    /** 混合检索中向量得分权重。 */
    private double vectorWeight = 0.7D;
    /** 混合检索中关键词得分权重。 */
    private double keywordWeight = 0.3D;
}
