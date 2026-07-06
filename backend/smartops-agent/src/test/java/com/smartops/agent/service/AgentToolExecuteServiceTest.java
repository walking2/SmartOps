package com.smartops.agent.service;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.agent.AgentToolExecutor;
import com.smartops.agent.agent.AgentToolRegistry;
import com.smartops.agent.dto.AgentToolExecuteRequest;
import com.smartops.agent.dto.AgentToolExecuteResult;
import com.smartops.agent.dto.StockQueryResultDTO;
import com.smartops.agent.security.CurrentUserService;
import com.smartops.agent.common.BusinessException;
import com.smartops.agent.common.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * AgentToolExecuteService 工具执行服务的单元测试：验证执行结果的统一封装，包括澄清标记、失败脱敏与未知工具处理。
 */
@ExtendWith(MockitoExtension.class)
class AgentToolExecuteServiceTest {
    @Mock private AgentToolRegistry registry;
    @Mock private AgentToolLogService logService;
    @Mock private AgentToolExecutor executor;
    @Mock private CurrentUserService currentUserService;
    private AgentToolExecuteService service;

    /** 使用 mock 依赖构造被测的工具执行服务。 */
    @BeforeEach
    void setUp() {
        service = new AgentToolExecuteService(registry, logService, currentUserService);
    }

    /** 给定工具返回需确认的结果，当执行工具时，应标记需要澄清、透出统一结果字段并剥离内部参数。 */
    @Test
    void wrapsClarificationUsingUnifiedFields() {
        AgentToolExecuteRequest request = request("query_purchase_summary");
        StockQueryResultDTO data = new StockQueryResultDTO();
        data.setNeedConfirm(true);
        when(registry.getExecutor(request.getToolName())).thenReturn(executor);
        when(executor.getDefinition()).thenReturn(new AgentToolDefinition());
        when(executor.execute(request.getParams())).thenReturn(data);

        AgentToolExecuteResult result = service.execute(request);

        assertTrue(result.getSuccess());
        assertTrue(result.isNeedClarification());
        assertSame(data, result.getResult());
        assertSame(data, result.getData());
        assertFalse(result.getArguments().containsKey("_conversationId"));
        assertNotNull(result.getCostTimeMs());
    }

    /** 给定工具执行抛出运行时异常，当封装结果时，应返回失败与通用提示语，不向外泄露内部异常信息。 */
    @Test
    void wrapsToolFailureWithoutLeakingInternalMessage() {
        AgentToolExecuteRequest request = request("query_purchase_summary");
        when(registry.getExecutor(request.getToolName())).thenReturn(executor);
        when(executor.getDefinition()).thenReturn(new AgentToolDefinition());
        when(executor.execute(request.getParams())).thenThrow(new RuntimeException("SQL connection details"));

        AgentToolExecuteResult result = service.execute(request);

        assertFalse(result.getSuccess());
        assertEquals("工具执行失败，请稍后重试", result.getErrorMessage());
        assertNull(result.getResult());
        assertNotNull(result.getCostTimeMs());
    }

    /** 给定请求的工具未在注册表中登记，当执行时，应返回统一格式的"工具不存在"失败结果。 */
    @Test
    void wrapsUnknownToolConsistently() {
        AgentToolExecuteRequest request = request("missing_tool");

        AgentToolExecuteResult result = service.execute(request);

        assertFalse(result.getSuccess());
        assertEquals("工具不存在：missing_tool", result.getErrorMessage());
        assertNotNull(result.getCostTimeMs());
    }

    /** 构造包含业务参数与内部 _conversationId 参数的工具执行请求。 */
    private AgentToolExecuteRequest request(String toolName) {
        AgentToolExecuteRequest request = new AgentToolExecuteRequest();
        request.setToolName(toolName);
        request.setParams(Map.of("vegetableName", "青菜", "_conversationId", "conversation-1"));
        return request;
    }
}
