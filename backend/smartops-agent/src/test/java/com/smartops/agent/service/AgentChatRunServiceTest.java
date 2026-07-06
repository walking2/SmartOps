package com.smartops.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartops.agent.common.ErrorCode;
import com.smartops.agent.dto.LlmToolCall;
import com.smartops.agent.mapper.AgentChatRunMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * AgentChatRunService 流式 run 状态机服务的单元测试：
 * 覆盖 resumable 判定矩阵、乐观锁抢占传参、safe* 降级与工具计划序列化往返。
 */
@ExtendWith(MockitoExtension.class)
class AgentChatRunServiceTest {
    @Mock private AgentChatRunMapper runMapper;
    private AgentChatRunService service;

    /** 用 mock mapper 与真实 ObjectMapper 构造被测服务。 */
    @BeforeEach
    void setUp() {
        service = new AgentChatRunService(runMapper, new ObjectMapper());
    }

    /** 给定可重试错误码与普通阶段，isResumableError 应返回 true。 */
    @Test
    void resumableErrorCodesInNormalPhaseAreResumable() {
        for (ErrorCode code : List.of(ErrorCode.LLM_CALL_FAILED, ErrorCode.DATABASE_ERROR, ErrorCode.INTERNAL_ERROR)) {
            assertTrue(service.isResumableError(code, RunPhase.SUMMARY), "应可续跑: " + code);
        }
    }

    /** 给定不可重试错误码，isResumableError 应返回 false。 */
    @Test
    void nonRetryableErrorCodesAreNotResumable() {
        for (ErrorCode code : List.of(ErrorCode.FORBIDDEN, ErrorCode.INVALID_ARGUMENT,
                ErrorCode.UNAUTHORIZED, ErrorCode.TOOL_NOT_FOUND, ErrorCode.RUN_CANCELLED)) {
            assertFalse(service.isResumableError(code, RunPhase.SUMMARY), "不应可续跑: " + code);
        }
    }

    /** 给定澄清恢复分支，即使错误码可重试也不可续跑。 */
    @Test
    void clarifyResumePhaseIsNeverResumable() {
        assertFalse(service.isResumableError(ErrorCode.LLM_CALL_FAILED, RunPhase.CLARIFY_RESUME));
    }

    /** 给定可重试错误且成功标记一行，safeMarkFailed 应返回 true。 */
    @Test
    void safeMarkFailedReturnsResumableWhenRowUpdated() {
        when(runMapper.markFailed(eq("run-1"), eq("LLM_CALL_FAILED"), anyString(), eq(true))).thenReturn(1);

        boolean resumable = service.safeMarkFailed("run-1", RunPhase.SUMMARY,
                ErrorCode.LLM_CALL_FAILED, "大模型超时");

        assertTrue(resumable);
    }

    /** 给定 run 已非 RUNNING（影响 0 行），safeMarkFailed 应返回 false。 */
    @Test
    void safeMarkFailedReturnsFalseWhenNoRowUpdated() {
        when(runMapper.markFailed(anyString(), anyString(), anyString(), anyBoolean())).thenReturn(0);

        assertFalse(service.safeMarkFailed("run-1", RunPhase.SUMMARY, ErrorCode.LLM_CALL_FAILED, "x"));
    }

    /** 给定 mapper 抛数据库异常，safeMarkFailed 应吞掉异常并返回 false（诚实降级）。 */
    @Test
    void safeMarkFailedSwallowsDataAccessException() {
        when(runMapper.markFailed(anyString(), anyString(), anyString(), anyBoolean()))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("db down"));

        assertFalse(service.safeMarkFailed("run-1", RunPhase.SUMMARY, ErrorCode.LLM_CALL_FAILED, "x"));
    }

    /** 给定 mapper 抛数据库异常，safeCreate 不应向外抛出（保证实时流不中断）。 */
    @Test
    void safeCreateSwallowsDataAccessException() {
        when(runMapper.insert(any()))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("db down"));

        assertDoesNotThrow(() -> service.safeCreate("run-1", "conv-1", 1L, "你好"));
    }

    /** 给定续跑抢占，应以 maxAttempt=3、时效窗口约 30 分钟前为条件调用 mapper。 */
    @Test
    void tryAcquireForResumePassesLimitAndWindow() {
        when(runMapper.tryAcquireForResume(eq("run-1"), eq(3), any(LocalDateTime.class))).thenReturn(1);
        LocalDateTime before = LocalDateTime.now().minusMinutes(31);

        boolean acquired = service.tryAcquireForResume("run-1");

        assertTrue(acquired);
        ArgumentCaptor<LocalDateTime> captor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(runMapper).tryAcquireForResume(eq("run-1"), eq(3), captor.capture());
        // 时效窗口起点应落在“30 分钟前”附近（用 31 分钟前作为宽松下界）
        assertTrue(captor.getValue().isAfter(before));
    }

    /** 给定合法工具计划 JSON，parseToolPlan 应能无损还原工具名与参数。 */
    @Test
    void parseToolPlanRoundTrips() throws Exception {
        LlmToolCall call = new LlmToolCall("call-1", "query_current_stock", Map.of("vegetableName", "白菜"));
        String json = new ObjectMapper().writeValueAsString(List.of(call));

        List<LlmToolCall> parsed = service.parseToolPlan(json);

        assertNotNull(parsed);
        assertEquals(1, parsed.size());
        assertEquals("query_current_stock", parsed.get(0).getToolName());
        assertEquals("白菜", parsed.get(0).getArguments().get("vegetableName"));
    }

    /** 给定损坏的 JSON，parseToolPlan 应返回 null（触发回退重新路由）。 */
    @Test
    void parseToolPlanReturnsNullOnBrokenJson() {
        assertNull(service.parseToolPlan("{ not valid json"));
        assertNull(service.parseToolPlan(null));
        assertNull(service.parseToolPlan(""));
    }
}
