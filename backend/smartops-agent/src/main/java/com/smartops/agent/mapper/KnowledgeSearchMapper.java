package com.smartops.agent.mapper;

import com.smartops.agent.knowledge.dto.KnowledgeSearchItem;
import com.smartops.agent.rag.KnowledgeVectorRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 基础版知识库关键词检索 Mapper。 */
@Mapper
public interface KnowledgeSearchMapper {
    /**
     * 检索当前生效版本中的公开或普通安全级别分块。
     *
     * @param keyword 核心关键词
     * @param docType 可选文档类型
     * @param department 可选部门
     * @param limit 最大返回数量
     * @return 按相关度排序的知识分块
     */
    List<KnowledgeSearchItem> search(
            @Param("keyword") String keyword,
            @Param("docType") String docType,
            @Param("department") String department,
            @Param("limit") Integer limit);

    /**
     * 读取需要写入向量数据库的当前有效知识分块。
     */
    List<KnowledgeVectorRecord> listActiveChunks(@Param("limit") Integer limit);
}
