package com.smartops.agent.controller;

import com.smartops.agent.common.ApiResponse;
import com.smartops.agent.knowledge.dto.KnowledgeIndexResult;
import com.smartops.agent.security.PermissionCodes;
import com.smartops.agent.service.KnowledgeIndexService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * 知识库索引维护入口。
 *
 * <p>当前用于开发阶段手动重建索引；RBAC 接入后必须限制为知识库管理员权限。</p>
 */
@RestController
@RequestMapping("/api/knowledge/index")
@RequiredArgsConstructor
public class KnowledgeIndexController {
    /** 知识库索引服务，负责 Embedding 生成与向量库写入。 */
    private final KnowledgeIndexService knowledgeIndexService;

    /**
     * 重新生成有效知识分块的 Embedding 并写入 Qdrant。
     *
     * 权限要求：仅管理员角色可调用（@PreAuthorize HAS_ADMIN_ROLE）。
     *
     * @param limit 本次重建的分块数量上限，为空时重建全部有效分块
     * @return 索引重建结果统计
     */
    @PostMapping("/rebuild")
    @PreAuthorize(PermissionCodes.HAS_ADMIN_ROLE)
    public ApiResponse<KnowledgeIndexResult> rebuild(
            @RequestParam(required = false) Integer limit) {
        return ApiResponse.success(knowledgeIndexService.rebuild(limit));
    }
}
