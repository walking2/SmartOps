package com.smartops.agent.rag;

import java.util.List;

/**
 * 文本向量化抽象，隔离 Ollama 与业务检索逻辑。
 */
public interface EmbeddingClient {
    /**
     * 批量生成向量。输入和输出顺序必须一致。
     *
     * @param texts 待向量化文本
     * @return 每段文本对应的向量
     */
    List<List<Double>> embed(List<String> texts);
}
