package com.smartops.agent.rag;

import com.smartops.agent.common.BusinessException;
import com.smartops.agent.common.ErrorCode;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.*;

/**
 * Qdrant REST 客户端，负责 collection 初始化、向量写入和语义召回。
 */
@Component
public class QdrantVectorStore {
    /** RAG 配置，提供 Qdrant 地址、collection 名称和相似度阈值。 */
    private final RagProperties properties;
    /** 指向 Qdrant REST API 的 HTTP 客户端。 */
    private final RestClient restClient;

    /**
     * 构造客户端并按配置的 Qdrant 地址初始化 RestClient。
     *
     * @param properties RAG 配置
     */
    public QdrantVectorStore(RagProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder().baseUrl(properties.getQdrantUrl()).build();
    }

    /**
     * collection 不存在时按实际 Embedding 维度创建 Cosine 索引。
     *
     * @param dimension 向量维度，须与 Embedding 模型输出一致
     */
    public void ensureCollection(int dimension) {
        try {
            // GET /collections/{name}/exists：先探测 collection 是否已创建，避免重复建表报错。
            Map<String, Object> response = restClient.get()
                    .uri("/collections/{name}/exists", properties.getCollectionName())
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            if (collectionExists(response)) {
                return;
            }
            // PUT /collections/{name}：vectors.size 为向量维度，distance=Cosine 表示余弦相似度。
            restClient.put()
                    .uri("/collections/{name}", properties.getCollectionName())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("vectors", Map.of(
                            "size", dimension,
                            "distance", "Cosine")))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception exception) {
            throw vectorStoreFailure();
        }
    }

    /**
     * 批量写入向量点。chunkId 作为 point ID，重复构建会覆盖旧向量。
     *
     * @param records 知识分块记录，与 vectors 按下标一一对应
     * @param vectors 分块对应的 Embedding 向量
     */
    public void upsert(List<KnowledgeVectorRecord> records, List<List<Double>> vectors) {
        if (records.size() != vectors.size()) {
            throw new IllegalArgumentException("知识分块数量与向量数量不一致");
        }
        // 组装 Qdrant point：id=分块主键，vector=向量，payload=召回后用于展示和过滤的业务字段。
        List<Map<String, Object>> points = new ArrayList<>();
        for (int i = 0; i < records.size(); i++) {
            KnowledgeVectorRecord record = records.get(i);
            points.add(Map.of(
                    "id", record.getChunkId(),
                    "vector", vectors.get(i),
                    "payload", payload(record)));
        }
        try {
            // PUT /collections/{name}/points?wait=true：wait=true 表示写入完成后才返回，保证后续检索可见。
            restClient.put()
                    .uri("/collections/{name}/points?wait=true", properties.getCollectionName())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("points", points))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception exception) {
            throw vectorStoreFailure();
        }
    }

    /**
     * 使用 Qdrant ANN 索引执行语义召回，并按 payload 做文档类型和部门过滤。
     *
     * @param vector     查询向量（用户问题的 Embedding）
     * @param docType    文档类型过滤条件，为空则不过滤
     * @param department 部门过滤条件，为空则不过滤
     * @param limit      最多返回的召回条数
     * @return 按相似度降序的召回结果，无命中时返回空列表
     */
    public List<QdrantSearchHit> search(List<Double> vector, String docType,
                                        String department, int limit) {
        // Qdrant Query API 请求体：query=查询向量，with_payload=true 表示返回业务字段，
        // score_threshold 过滤低相似度结果。
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("query", vector);
        request.put("limit", limit);
        request.put("with_payload", true);
        request.put("score_threshold", properties.getScoreThreshold());
        // filter.must：payload 精确匹配条件，全部满足才会被召回。
        List<Map<String, Object>> must = new ArrayList<>();
        addMatchFilter(must, "docType", docType);
        addMatchFilter(must, "department", department);
        if (!must.isEmpty()) {
            request.put("filter", Map.of("must", must));
        }
        try {
            // POST /collections/{name}/points/query：Qdrant 统一查询端点。
            Map<String, Object> response = restClient.post()
                    .uri("/collections/{name}/points/query", properties.getCollectionName())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            return parseHits(response);
        } catch (Exception exception) {
            throw vectorStoreFailure();
        }
    }

    /**
     * 把知识分块记录转换成 Qdrant point 的 payload，字段用于召回后的展示、引用和过滤。
     */
    private Map<String, Object> payload(KnowledgeVectorRecord record) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("documentId", record.getDocumentId());
        payload.put("versionId", record.getVersionId());
        payload.put("chunkId", record.getChunkId());
        payload.put("title", record.getTitle());
        payload.put("chunkTitle", record.getChunkTitle());
        payload.put("content", record.getContent());
        payload.put("docType", record.getDocType());
        payload.put("department", record.getDepartment());
        payload.put("version", record.getVersion());
        payload.put("sourcePage", record.getSourcePage());
        payload.put("sourceSection", record.getSourceSection());
        return payload;
    }

    /**
     * 解析 exists 接口响应。Qdrant 返回结构为 {"result": {"exists": true/false}}。
     */
    @SuppressWarnings("unchecked")
    private boolean collectionExists(Map<String, Object> response) {
        if (response == null || !(response.get("result") instanceof Map<?, ?> result)) {
            return false;
        }
        return Boolean.TRUE.equals(result.get("exists"));
    }

    /**
     * 解析 Query API 响应。返回结构为 {"result": {"points": [{id, score, payload}, ...]}}。
     */
    @SuppressWarnings("unchecked")
    private List<QdrantSearchHit> parseHits(Map<String, Object> response) {
        if (response == null || !(response.get("result") instanceof Map<?, ?> result)
                || !(result.get("points") instanceof List<?> points)) {
            return List.of();
        }
        List<QdrantSearchHit> hits = new ArrayList<>();
        for (Object pointObject : points) {
            if (!(pointObject instanceof Map<?, ?> point)) continue;
            QdrantSearchHit hit = new QdrantSearchHit();
            hit.setId(String.valueOf(point.get("id")));
            // score 为余弦相似度，越大越相似；缺失时按 0 处理。
            Object score = point.get("score");
            hit.setScore(score instanceof Number number ? number.doubleValue() : 0D);
            Object payload = point.get("payload");
            hit.setPayload(payload instanceof Map<?, ?> map
                    ? (Map<String, Object>) map : Map.of());
            hits.add(hit);
        }
        return hits;
    }

    /**
     * 值非空时追加一个 Qdrant match 过滤条件（payload 字段精确匹配）。
     */
    private void addMatchFilter(List<Map<String, Object>> must, String key, String value) {
        if (value != null && !value.isBlank()) {
            must.add(Map.of("key", key, "match", Map.of("value", value)));
        }
    }

    /**
     * 统一创建向量库调用异常，不向调用方暴露 Qdrant 地址和底层错误细节。
     */
    private BusinessException vectorStoreFailure() {
        return new BusinessException(ErrorCode.LLM_CALL_FAILED,
                "向量数据库暂时不可用");
    }
}
