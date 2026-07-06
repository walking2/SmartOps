package com.smartops.agent.service;

import com.smartops.agent.knowledge.dto.KnowledgeSearchItem;
import com.smartops.agent.knowledge.dto.KnowledgeSearchResult;
import com.smartops.agent.mapper.KnowledgeSearchMapper;
import com.smartops.agent.rag.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * KnowledgeSearchService 知识库检索服务的单元测试：
 * 覆盖关键词清洗、来源汇总、文档类型校验、空结果建议与关键词+向量混合检索的合并逻辑。
 */
@ExtendWith(MockitoExtension.class)
class KnowledgeSearchServiceTest {
    @Mock private KnowledgeSearchMapper mapper;
    @Mock private EmbeddingClient embeddingClient;
    @Mock private QdrantVectorStore vectorStore;
    private KnowledgeSearchService service;

    /** 构造被测服务，并为向量化与向量检索提供默认的宽松打桩（默认向量检索无命中）。 */
    @BeforeEach
    void setUp() {
        RagProperties properties = new RagProperties();
        service = new KnowledgeSearchService(mapper, embeddingClient, vectorStore, properties);
        lenient().when(embeddingClient.embed(anyList()))
                .thenReturn(List.of(List.of(1D, 0D)));
        lenient().when(vectorStore.search(anyList(), any(), any(), anyInt()))
                .thenReturn(List.of());
    }

    /** 给定带疑问句包装的查询语句，当检索时，应剥离"请问…是什么"等修饰词并生成来源引用与命中统计。 */
    @Test
    void removesQuestionWrapperAndBuildsSourceSummary() {
        KnowledgeSearchItem first = item(1L, "采购入库操作流程");
        KnowledgeSearchItem second = item(1L, "采购入库操作流程");
        second.setChunkId(2L);
        when(mapper.search("采购入库流程", "PROCESS", "purchase", 5))
                .thenReturn(List.of(first, second));

        KnowledgeSearchResult result = service.search(
                "请问采购入库流程是什么？", "process", "purchase", null);

        assertEquals("采购入库流程", result.getQueryCondition().get("keyword"));
        assertEquals(2, result.getSummary().get("matchedChunkCount"));
        assertEquals(1L, result.getSummary().get("matchedDocumentCount"));
        assertEquals(2, result.getSources().size());
        assertEquals("来源1", result.getItems().get(0).getReference());
        assertEquals("来源1", result.getSources().get(0).getReference());
        assertEquals(1L, result.getSources().get(0).getDocumentId());
        assertEquals(result.getItems().get(0).getChunkId(), result.getSources().get(0).getChunkId());
        assertTrue(result.getSuggestion().contains("依据"));
    }

    /** 给定不支持的文档类型 UNKNOWN，当检索时，应抛出参数异常且不触达数据库。 */
    @Test
    void rejectsUnsupportedDocumentType() {
        assertThrows(IllegalArgumentException.class,
                () -> service.search("采购流程", "UNKNOWN", null, null));
        verifyNoInteractions(mapper);
    }

    /** 给定检索无任何命中，当返回结果时，条目应为空并附带"未检索到"的友好提示建议。 */
    @Test
    void returnsHelpfulSuggestionWhenNothingMatches() {
        when(mapper.search("冷链运输", null, null, 5)).thenReturn(List.of());

        KnowledgeSearchResult result = service.search("冷链运输", null, null, 5);

        assertTrue(result.getItems().isEmpty());
        assertTrue(result.getSuggestion().contains("未检索到"));
    }

    /** 给定关键词检索与向量检索命中同一分块，当合并结果时，应按 chunkId 去重为一条并标记为 HYBRID 混合来源。 */
    @Test
    void mergesKeywordAndQdrantHitsByChunkId() {
        KnowledgeSearchItem keywordItem = item(1L, "采购入库操作流程");
        keywordItem.setChunkId(10L);
        keywordItem.setRelevanceScore(40);
        when(mapper.search("采购入库", null, null, 5))
                .thenReturn(List.of(keywordItem));
        QdrantSearchHit hit = new QdrantSearchHit();
        hit.setId("10");
        hit.setScore(0.9D);
        hit.setPayload(java.util.Map.of(
                "chunkId", 10L,
                "documentId", 1L,
                "title", "采购入库操作流程",
                "content", "采购到货后应先验收"));
        when(vectorStore.search(anyList(), isNull(), isNull(), eq(5)))
                .thenReturn(List.of(hit));

        KnowledgeSearchResult result = service.search("采购入库", null, null, 5);

        assertEquals(1, result.getItems().size());
        assertEquals("HYBRID", result.getItems().get(0).getRetrievalSource());
        assertEquals(0.9D, result.getItems().get(0).getSemanticScore());
        assertEquals("HYBRID", result.getSummary().get("retrievalMode"));
    }

    /** 构造指定文档 ID 与标题的检索命中条目，简化测试数据准备。 */
    private KnowledgeSearchItem item(Long documentId, String title) {
        KnowledgeSearchItem item = new KnowledgeSearchItem();
        item.setDocumentId(documentId);
        item.setChunkId(documentId);
        item.setTitle(title);
        item.setRelevanceScore(30);
        return item;
    }
}
