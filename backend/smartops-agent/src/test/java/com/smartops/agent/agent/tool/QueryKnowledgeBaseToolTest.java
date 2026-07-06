package com.smartops.agent.agent.tool;

import com.smartops.agent.security.PermissionCodes;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.service.KnowledgeSearchService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * QueryKnowledgeBaseTool 知识库查询工具的单元测试：校验工具名、类型、权限码及参数契约。
 */
class QueryKnowledgeBaseToolTest {
    /** 给定知识库查询工具，当读取其定义时，应声明员工只读权限、非危险类型，且 keyword 为必填参数。 */
    @Test
    void declaresSafeKnowledgeToolContract() {
        QueryKnowledgeBaseTool tool =
                new QueryKnowledgeBaseTool(mock(KnowledgeSearchService.class));

        AgentToolDefinition definition = tool.getDefinition();

        assertEquals("query_knowledge_base", tool.getToolName());
        assertEquals("QUERY", definition.getToolType());
        assertEquals(PermissionCodes.KB_EMPLOYEE_READ, definition.getPermissionCode());
        assertFalse(definition.getDangerous());
        assertTrue(definition.getParams().stream()
                .anyMatch(param -> "keyword".equals(param.getName()) && param.getRequired()));
    }
}
