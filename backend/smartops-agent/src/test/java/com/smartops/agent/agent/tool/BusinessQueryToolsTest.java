package com.smartops.agent.agent.tool;

import com.smartops.agent.service.BusinessOperationQueryService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * 业务查询类 Agent 工具（应付账款/中转站库存/损耗分析/库存预警）的单元测试：校验工具契约声明的一致性。
 */
class BusinessQueryToolsTest {
    // mock 业务运营查询服务，仅用于构造工具实例，不触发真实查询
    private final BusinessOperationQueryService service = mock(BusinessOperationQueryService.class);

    /** 给定全部业务查询工具，当检查其定义时，工具名应为 snake_case、类型为 QUERY、声明权限码且标记为非危险。 */
    @Test
    void allToolsUseSnakeCaseAndDeclarePermissions() {
        var tools = java.util.List.of(
                new QuerySupplierPayableTool(service),
                new QueryTransferStationStockTool(service),
                new AnalyzeDamageLossTool(service),
                new QueryStockWarningTool(service));

        tools.forEach(tool -> {
            assertTrue(tool.getToolName().matches("[a-z]+(_[a-z]+)+"));
            assertEquals("QUERY", tool.getDefinition().getToolType());
            assertNotNull(tool.getDefinition().getPermissionCode());
            assertFalse(tool.getDefinition().getDangerous());
        });
    }
}
