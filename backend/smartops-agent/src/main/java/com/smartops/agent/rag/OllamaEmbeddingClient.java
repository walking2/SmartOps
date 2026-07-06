package com.smartops.agent.rag;

import com.smartops.agent.common.BusinessException;
import com.smartops.agent.common.ErrorCode;
import lombok.Data;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 通过 Ollama /api/embed 调用本地 Embedding 模型。
 */
@Component
public class OllamaEmbeddingClient implements EmbeddingClient {
    /** RAG 配置，提供 Ollama 地址和 Embedding 模型名。 */
    private final RagProperties properties;
    /** 指向 Ollama 服务的 HTTP 客户端。 */
    private final RestClient restClient;

    /**
     * 构造客户端并按配置的 Ollama 地址初始化 RestClient。
     *
     * @param properties RAG 配置
     */
    public OllamaEmbeddingClient(RagProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder().baseUrl(properties.getBaseUrl()).build();
    }

    /**
     * 调用 Ollama /api/embed 批量生成向量，返回顺序与输入文本一致。
     *
     * @param texts 待向量化文本，空集合直接返回空结果
     * @return 每段文本对应的向量
     */
    @Override
    public List<List<Double>> embed(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        // Ollama /api/embed 请求体：model=模型名，input=文本数组，truncate=超长时自动截断而不是报错。
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getEmbeddingModel());
        body.put("input", texts);
        body.put("truncate", true);
        try {
            OllamaEmbedResponse response = restClient.post()
                    .uri("/api/embed")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(OllamaEmbedResponse.class);
            // embeddings 数量必须与输入一一对应，否则无法按下标回填到分块。
            if (response == null || response.getEmbeddings() == null
                    || response.getEmbeddings().size() != texts.size()) {
                throw new BusinessException(ErrorCode.LLM_CALL_FAILED,
                        "Embedding 服务返回结果不完整");
            }
            return response.getEmbeddings();
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            // 不把本地服务地址和底层连接异常返回给调用方。
            throw new BusinessException(ErrorCode.LLM_CALL_FAILED,
                    "Embedding 服务暂时不可用");
        }
    }

    /** Ollama /api/embed 响应体映射。 */
    @Data
    private static class OllamaEmbedResponse {
        /** 实际执行推理的模型名。 */
        private String model;
        /** 与输入顺序一致的向量数组。 */
        private List<List<Double>> embeddings;
    }
}
