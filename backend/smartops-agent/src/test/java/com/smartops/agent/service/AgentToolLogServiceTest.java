package com.smartops.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.domain.AgentToolLog;
import com.smartops.agent.dto.AgentToolExecuteRequest;
import com.smartops.agent.dto.StockQueryResultDTO;
import com.smartops.agent.mapper.AgentToolLogMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * AgentToolLogService 工具执行日志服务的单元测试：验证待执行日志的创建（含内部参数过滤）与执行完成状态回写。
 */
@ExtendWith(MockitoExtension.class)
class AgentToolLogServiceTest {
    @Mock private AgentToolLogMapper mapper;
    private AgentToolLogService service;

    /** 使用 mock 的日志 Mapper 构造被测服务。 */
    @BeforeEach
    void setUp() {
        service = new AgentToolLogService(mapper, new ObjectMapper());
    }

    /** 给定包含内部下划线参数的执行请求，当创建待执行日志时，应记录业务参数并过滤 _conversationId 等内部参数。 */
    @Test
    void createPendingRemovesInternalParameters() {
        // 模拟 MyBatis useGeneratedKeys 回填日志主键。
        doAnswer(invocation -> {
            ((AgentToolLog) invocation.getArgument(0)).setId(100L);
            return 1;
        }).when(mapper).insert(any());
        AgentToolExecuteRequest request = new AgentToolExecuteRequest();
        request.setToolName("query_purchase_summary");
        request.setConversationId("conversation-1");
        request.setParams(Map.of("vegetableName", "青菜", "_conversationId", "conversation-1"));
        AgentToolDefinition definition = new AgentToolDefinition();
        definition.setToolType("QUERY");
        definition.setPermissionCode("tool.purchase.query");

        AgentToolLog log = service.createPending(request, definition);

        assertEquals("PENDING", log.getExecuteStatus());
        assertTrue(log.getPermissionPassed());
        assertTrue(log.getRequestParams().contains("vegetableName"));
        assertFalse(log.getRequestParams().contains("_conversationId"));
        assertEquals(0L, log.getUserId());
    }

    /** 给定执行结果为需确认，当完成日志回写时，状态应标记为 NEED_CLARIFICATION 并记录耗时。 */
    @Test
    void completeMarksClarificationStatus() {
        AgentToolLog log = new AgentToolLog();
        log.setId(100L);
        StockQueryResultDTO result = new StockQueryResultDTO();
        result.setNeedConfirm(true);

        service.complete(log, result, 25L);

        assertEquals("NEED_CLARIFICATION", log.getExecuteStatus());
        assertEquals(25, log.getCostTimeMs());
        verify(mapper).updateExecutionResult(log);
    }
}
