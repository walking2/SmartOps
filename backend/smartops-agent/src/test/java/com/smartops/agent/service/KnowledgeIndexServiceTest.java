package com.smartops.agent.service;

import com.smartops.agent.knowledge.dto.KnowledgeIndexResult;
import com.smartops.agent.mapper.KnowledgeSearchMapper;
import com.smartops.agent.rag.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/**
 * KnowledgeIndexService 知识库向量索引服务的单元测试：验证重建索引时的分块加载、向量化与写入向量库流程。
 */
@ExtendWith(MockitoExtension.class)
class KnowledgeIndexServiceTest {
    // mock 依赖：知识分块 Mapper、向量化客户端与 Qdrant 向量库
    @Mock private KnowledgeSearchMapper mapper;
    @Mock private EmbeddingClient embeddingClient;
    @Mock private QdrantVectorStore vectorStore;

    /** 给定存在有效知识分块，当重建索引时，应完成向量化、按维度建集合并将分块与向量写入向量库。 */
    @Test
    void rebuildEmbedsAndUpsertsActiveChunks() {
        RagProperties properties = new RagProperties();
        KnowledgeIndexService service = new KnowledgeIndexService(
                mapper, embeddingClient, vectorStore, properties);
        KnowledgeVectorRecord record = new KnowledgeVectorRecord();
        record.setChunkId(10L);
        record.setTitle("采购入库");
        record.setChunkTitle("验收步骤");
        record.setContent("到货后核对并称重");
        when(mapper.listActiveChunks(500)).thenReturn(List.of(record));
        when(embeddingClient.embed(anyList())).thenReturn(List.of(List.of(0.1D, 0.2D, 0.3D)));

        KnowledgeIndexResult result = service.rebuild(null);

        assertEquals(1, result.getIndexedChunkCount());
        assertEquals(3, result.getVectorDimension());
        verify(vectorStore).ensureCollection(3);
        verify(vectorStore).upsert(eq(List.of(record)), anyList());
    }
}
