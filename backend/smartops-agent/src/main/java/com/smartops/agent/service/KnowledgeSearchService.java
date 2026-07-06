package com.smartops.agent.service;

import com.smartops.agent.knowledge.dto.KnowledgeSearchItem;
import com.smartops.agent.knowledge.dto.KnowledgeSearchResult;
import com.smartops.agent.knowledge.dto.KnowledgeSourceDTO;
import com.smartops.agent.mapper.KnowledgeSearchMapper;
import com.smartops.agent.rag.EmbeddingClient;
import com.smartops.agent.rag.QdrantSearchHit;
import com.smartops.agent.rag.QdrantVectorStore;
import com.smartops.agent.rag.RagProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.*;

/**
 * 知识库混合检索服务：MySQL 关键词召回 + Qdrant 语义召回。
 */
@Service
@RequiredArgsConstructor
public class KnowledgeSearchService {
    /** 允许的文档类型白名单，防止任意值进入动态查询条件。 */
    private static final Set<String> DOC_TYPES =
            Set.of("POLICY", "PROCESS", "RULE", "MANUAL", "REPORT");
    /** 知识库 Mapper：MySQL 关键词召回。 */
    private final KnowledgeSearchMapper mapper;
    /** Embedding 客户端：查询文本向量化。 */
    private final EmbeddingClient embeddingClient;
    /** Qdrant 向量库：语义召回。 */
    private final QdrantVectorStore vectorStore;
    /** RAG 配置：Embedding 模型、混合排序权重等。 */
    private final RagProperties properties;

    /**
     * 同时执行关键词召回和 Qdrant 语义召回，再按配置权重合并排序。
     *
     * @param keyword 核心业务关键词，不能为空
     * @param docType 可选文档类型
     * @param department 可选所属部门
     * @param limit 返回分块数量，默认 5、最大 10
     * @return 命中分块、来源信息、命中统计和回答约束
     */
    public KnowledgeSearchResult search(String keyword, String docType,
                                        String department, Integer limit) {
        String safeKeyword = normalizeKeyword(keyword);
        String safeDocType = normalizeDocType(docType);
        String safeDepartment = trimToNull(department);
        // 限制上下文数量，避免一次工具结果过大挤占模型上下文窗口。
        int safeLimit = limit == null ? 5 : Math.min(Math.max(limit, 1), 10);
        List<KnowledgeSearchItem> keywordItems = mapper.search(
                safeKeyword, safeDocType, safeDepartment, safeLimit);
        keywordItems = keywordItems == null ? List.of() : keywordItems;

        // 查询文本必须与文档使用同一个 Embedding 模型，否则相似度没有意义。
        List<Double> queryVector = embeddingClient.embed(List.of(safeKeyword)).get(0);
        List<QdrantSearchHit> vectorHits = vectorStore.search(
                queryVector, safeDocType, safeDepartment, safeLimit);
        List<KnowledgeSearchItem> items = mergeResults(keywordItems, vectorHits, safeLimit);

        KnowledgeSearchResult result = new KnowledgeSearchResult();
        result.getQueryCondition().put("keyword", safeKeyword);
        result.getQueryCondition().put("docType", safeDocType);
        result.getQueryCondition().put("department", safeDepartment);
        result.getQueryCondition().put("limit", safeLimit);
        result.setItems(items);
        result.setSources(buildSources(items));
        result.getSummary().put("matchedChunkCount", items.size());
        result.getSummary().put("retrievalMode", "HYBRID");
        result.getSummary().put("embeddingModel", properties.getEmbeddingModel());
        // 文档数量按 documentId 去重；一个文档可能命中多个分块。
        result.getSummary().put("matchedDocumentCount",
                items.stream().map(KnowledgeSearchItem::getDocumentId).distinct().count());
        result.setSuggestion(items.isEmpty()
                ? "未检索到相关制度内容，请换用更短、更明确的业务关键词。"
                : "回答必须以检索内容为依据，并标明文档标题或章节来源。");
        return result;
    }

    /** 为每个命中分块生成“来源N”编号并构建可追溯的来源列表。 */
    private List<KnowledgeSourceDTO> buildSources(List<KnowledgeSearchItem> items) {
        List<KnowledgeSourceDTO> sources = new ArrayList<>();
        for (int index = 0; index < items.size(); index++) {
            KnowledgeSearchItem item = items.get(index);
            // 用 Unicode 码点拼出“来源”二字，规避源文件编码问题
            String reference = Character.toString((char) 0x6765) + (char) 0x6e90 + (index + 1);
            item.setReference(reference);

            KnowledgeSourceDTO source = new KnowledgeSourceDTO();
            source.setReference(reference);
            source.setDocumentId(item.getDocumentId());
            source.setVersionId(item.getVersionId());
            source.setChunkId(item.getChunkId());
            source.setTitle(item.getTitle());
            source.setVersion(item.getVersion());
            source.setSection(item.getSourceSection());
            source.setPage(item.getSourcePage());
            sources.add(source);
        }
        return List.copyOf(sources);
    }

    /**
     * 以 chunkId 去重合并两路结果。
     * 关键词相关度最高约为 60 分，归一化后再与 Qdrant 相似度加权。
     */
    private List<KnowledgeSearchItem> mergeResults(List<KnowledgeSearchItem> keywordItems,
                                                   List<QdrantSearchHit> vectorHits,
                                                   int limit) {
        Map<Long, KnowledgeSearchItem> merged = new LinkedHashMap<>();
        for (KnowledgeSearchItem item : keywordItems) {
            double keywordScore = Math.min(
                    Optional.ofNullable(item.getRelevanceScore()).orElse(0) / 60D, 1D);
            item.setSemanticScore(0D);
            item.setHybridScore(keywordScore * properties.getKeywordWeight());
            item.setRetrievalSource("KEYWORD");
            merged.put(item.getChunkId(), item);
        }
        for (QdrantSearchHit hit : vectorHits) {
            Long chunkId = longValue(hit.getPayload().get("chunkId"));
            if (chunkId == null) continue;
            KnowledgeSearchItem item = merged.computeIfAbsent(
                    chunkId, ignored -> fromPayload(hit.getPayload()));
            double keywordPart = Optional.ofNullable(item.getHybridScore()).orElse(0D);
            item.setSemanticScore(hit.getScore());
            item.setHybridScore(keywordPart + hit.getScore() * properties.getVectorWeight());
            item.setRetrievalSource("KEYWORD".equals(item.getRetrievalSource())
                    ? "HYBRID" : "VECTOR");
        }
        return merged.values().stream()
                .sorted(Comparator.comparing(
                        KnowledgeSearchItem::getHybridScore,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(limit)
                .toList();
    }

    /** 将 Qdrant payload 还原为提供给大模型的知识分块。 */
    private KnowledgeSearchItem fromPayload(Map<String, Object> payload) {
        KnowledgeSearchItem item = new KnowledgeSearchItem();
        item.setDocumentId(longValue(payload.get("documentId")));
        item.setVersionId(longValue(payload.get("versionId")));
        item.setChunkId(longValue(payload.get("chunkId")));
        item.setTitle(stringValue(payload.get("title")));
        item.setChunkTitle(stringValue(payload.get("chunkTitle")));
        item.setContent(stringValue(payload.get("content")));
        item.setDocType(stringValue(payload.get("docType")));
        item.setDepartment(stringValue(payload.get("department")));
        item.setVersion(stringValue(payload.get("version")));
        item.setSourcePage(integerValue(payload.get("sourcePage")));
        item.setSourceSection(stringValue(payload.get("sourceSection")));
        item.setRelevanceScore(0);
        item.setRetrievalSource("VECTOR");
        return item;
    }

    /** payload 值安全转 Long（非数字返回 null）。 */
    private Long longValue(Object value) {
        return value instanceof Number number ? number.longValue() : null;
    }

    /** payload 值安全转 Integer（非数字返回 null）。 */
    private Integer integerValue(Object value) {
        return value instanceof Number number ? number.intValue() : null;
    }

    /** payload 值安全转字符串（null 原样返回）。 */
    private String stringValue(Object value) {
        return value == null ? null : value.toString();
    }

    /**
     * 清理常见问句外壳，让基础 LIKE 查询尽量使用核心业务词。
     * 该规则仍服务于关键词召回；语义召回不会依赖完全一致的字面表达。
     */
    private String normalizeKeyword(String value) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException("keyword 不能为空");
        }
        // 去掉常见问句外壳，提高基础 LIKE 检索的命中率。
        String keyword = value.trim()
                .replace("请问", "")
                .replace("是什么", "")
                .replace("怎么做", "")
                .replace("如何", "")
                .replace("？", "")
                .replace("?", "")
                .trim();
        if (keyword.length() < 2) {
            throw new IllegalArgumentException("keyword 至少需要两个字符");
        }
        return keyword;
    }

    /**
     * 校验并标准化文档类型，防止任意字符串进入动态查询条件。
     */
    private String normalizeDocType(String value) {
        if (!StringUtils.hasText(value)) return null;
        String type = value.trim().toUpperCase(Locale.ROOT);
        if (!DOC_TYPES.contains(type)) {
            throw new IllegalArgumentException("docType 不在支持范围内");
        }
        return type;
    }

    /** 将空白部门转换为 null。 */
    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
