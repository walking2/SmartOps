package com.smartops.agent.service;

import com.smartops.agent.knowledge.dto.KnowledgeIndexResult;
import com.smartops.agent.mapper.KnowledgeSearchMapper;
import com.smartops.agent.rag.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 将 MySQL 中的有效知识分块向量化并写入 Qdrant。
 */
@Service
@RequiredArgsConstructor
public class KnowledgeIndexService {
    /** 知识库 Mapper：读取待索引的有效分块。 */
    private final KnowledgeSearchMapper mapper;
    /** Embedding 客户端：文本批量向量化。 */
    private final EmbeddingClient embeddingClient;
    /** Qdrant 向量库：collection 管理与向量写入。 */
    private final QdrantVectorStore vectorStore;
    /** RAG 配置：模型名、collection 名等。 */
    private final RagProperties properties;

    /**
     * 重建指定数量的知识分块索引。
     *
     * <p>chunkId 作为 Qdrant point ID，因此重复执行是覆盖更新，不会产生重复向量。</p>
     *
     * @param limit 最大索引分块数，限制为 1～1000
     * @return 索引数量、向量维度、模型和 collection
     */
    public KnowledgeIndexResult rebuild(Integer limit) {
        int safeLimit = limit == null ? 500 : Math.min(Math.max(limit, 1), 1000);
        List<KnowledgeVectorRecord> records = mapper.listActiveChunks(safeLimit);
        if (records == null || records.isEmpty()) {
            return new KnowledgeIndexResult(0, 0, properties.getEmbeddingModel(),
                    properties.getCollectionName());
        }
        // 标题、章节和正文共同参与向量化，使短问题也能匹配到文档主题。
        List<String> texts = records.stream().map(this::embeddingText).toList();
        List<List<Double>> vectors = embeddingClient.embed(texts);
        int dimension = validateVectors(records.size(), vectors);
        vectorStore.ensureCollection(dimension);
        vectorStore.upsert(records, vectors);
        return new KnowledgeIndexResult(records.size(), dimension,
                properties.getEmbeddingModel(), properties.getCollectionName());
    }

    /** 拼接参与向量化的文本：文档标题 + 分块标题 + 正文。 */
    private String embeddingText(KnowledgeVectorRecord record) {
        return String.join("\n",
                nullToEmpty(record.getTitle()),
                nullToEmpty(record.getChunkTitle()),
                nullToEmpty(record.getContent()));
    }

    /** 校验向量数量与分块一致、维度统一，返回向量维度。 */
    private int validateVectors(int expectedCount, List<List<Double>> vectors) {
        if (vectors == null || vectors.size() != expectedCount || vectors.get(0).isEmpty()) {
            throw new IllegalStateException("Embedding 结果数量或维度不正确");
        }
        int dimension = vectors.get(0).size();
        boolean invalid = vectors.stream().anyMatch(vector -> vector.size() != dimension);
        if (invalid) {
            throw new IllegalStateException("Embedding 向量维度不一致");
        }
        return dimension;
    }

    /** null 兜底为空字符串，避免拼接向量化文本时出现 "null"。 */
    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
