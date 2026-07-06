package com.smartops.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartops.agent.agent.AgentToolRegistry;
import com.smartops.agent.agent.client.LlmClient;
import com.smartops.agent.common.BusinessException;
import com.smartops.agent.common.ErrorCode;
import com.smartops.agent.domain.AgentChatRun;
import com.smartops.agent.domain.AgentChatStep;
import com.smartops.agent.domain.AgentToolLog;
import com.smartops.agent.dto.AgentToolExecuteResult;
import com.smartops.agent.dto.ConversationMessage;
import com.smartops.agent.dto.LlmToolCall;
import com.smartops.agent.mapper.AgentChatStepMapper;
import com.smartops.agent.security.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * AgentChatStreamService 断点续跑（resume）的单元测试：
 * 覆盖 SUMMARY 断点全量复用、TOOL 断点部分重跑、各类不可续跑拦截与僵尸检测。
 */
class AgentChatStreamResumeTest {

    private final AgentToolRegistry agentToolRegistry = mock(AgentToolRegistry.class);
    private final AgentToolExecuteService agentToolExecuteService = mock(AgentToolExecuteService.class);
    private final LlmClient llmClient = mock(LlmClient.class);
    private final AgentClarificationService agentClarificationService = mock(AgentClarificationService.class);
    private final AgentConversationService agentConversationService = mock(AgentConversationService.class);
    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final AgentChatStepMapper stepMapper = mock(AgentChatStepMapper.class);
    private final AgentChatRunService runService = mock(AgentChatRunService.class);
    private final AgentToolLogService agentToolLogService = mock(AgentToolLogService.class);

    private AgentChatStreamService streamService;
    private AgentChatStreamRegistry registry;

    /** 构造被测流式服务：同线程执行器让 processResume 同步跑完，步骤落库自动生成递增主键。 */
    @BeforeEach
    void setUp() {
        registry = Mockito.spy(new AgentChatStreamRegistry(new InlineAsyncTaskExecutor()));
        AgentChatStepService stepService = new AgentChatStepService(stepMapper, registry, new ObjectMapper());
        streamService = new AgentChatStreamService(
                agentToolRegistry, agentToolExecuteService, llmClient, agentClarificationService,
                agentConversationService, currentUserService, registry, stepService,
                runService, agentToolLogService);

        AtomicLong idGenerator = new AtomicLong(1);
        Mockito.doAnswer(invocation -> {
            AgentChatStep step = invocation.getArgument(0);
            step.setId(idGenerator.getAndIncrement());
            return 1;
        }).when(stepMapper).insert(any(AgentChatStep.class));
    }

    /** 给定 SUMMARY 断点且两个工具结果均可复原，续跑应零调用工具、直接总结并成功收尾。 */
    @Test
    void resumeFromSummaryReusesAllToolResults() {
        String runId = "run-1";
        when(currentUserService.getUserId()).thenReturn(100L);
        AgentChatRun run = run(runId, "FAILED", "SUMMARY", 100L, 2);
        when(runService.findByRunId(runId)).thenReturn(run);
        when(runService.tryAcquireForResume(runId)).thenReturn(true);
        LlmToolCall c1 = new LlmToolCall("call-1", "query_current_stock", Map.of());
        LlmToolCall c2 = new LlmToolCall("call-2", "query_stock_warning", Map.of());
        when(runService.parseToolPlan(any())).thenReturn(List.of(c1, c2));
        when(agentConversationService.loadHistoryForResume(eq(100L), anyString(), any()))
                .thenReturn(List.<ConversationMessage>of());
        AgentToolLog log1 = toolLog("call-1", "query_current_stock");
        AgentToolLog log2 = toolLog("call-2", "query_stock_warning");
        when(agentToolLogService.findSuccessResults(runId)).thenReturn(List.of(log1, log2));
        when(agentToolLogService.toReusableResult(log1)).thenReturn(successResult("query_current_stock"));
        when(agentToolLogService.toReusableResult(log2)).thenReturn(successResult("query_stock_warning"));
        when(llmClient.summarizeToolResult(any(), any(), any(), any())).thenReturn("综合运营情况良好。");

        streamService.resumeStream(runId);

        // 全部结果复用：不重新执行任何工具
        verifyNoInteractions(agentToolExecuteService);
        verify(llmClient).summarizeToolResult(any(), any(), any(), any());
        verify(runService).safeMarkCompleted(runId);
        List<String> eventTypes = capturedEventTypes();
        assertThat(eventTypes).contains("step", "answer_completed", "run_completed");
    }

    /** 给定 TOOL 断点且仅部分工具结果可复原，续跑应只重跑缺失的工具、复用已成功的。 */
    @Test
    void resumeFromToolRerunsOnlyMissingTools() {
        String runId = "run-2";
        when(currentUserService.getUserId()).thenReturn(100L);
        AgentChatRun run = run(runId, "FAILED", "TOOL", 100L, 2);
        when(runService.findByRunId(runId)).thenReturn(run);
        when(runService.tryAcquireForResume(runId)).thenReturn(true);
        LlmToolCall c1 = new LlmToolCall("call-1", "query_current_stock", Map.of());
        LlmToolCall c2 = new LlmToolCall("call-2", "query_stock_warning", Map.of());
        when(runService.parseToolPlan(any())).thenReturn(List.of(c1, c2));
        when(agentConversationService.loadHistoryForResume(eq(100L), anyString(), any()))
                .thenReturn(List.<ConversationMessage>of());
        // 只有 call-1 有成功结果可复用
        AgentToolLog log1 = toolLog("call-1", "query_current_stock");
        when(agentToolLogService.findSuccessResults(runId)).thenReturn(List.of(log1));
        when(agentToolLogService.toReusableResult(log1)).thenReturn(successResult("query_current_stock"));
        // call-2 需要重新执行
        when(agentToolExecuteService.execute(any())).thenReturn(successResult("query_stock_warning"));
        when(llmClient.summarizeToolResult(any(), any(), any(), any())).thenReturn("综合运营情况良好。");

        streamService.resumeStream(runId);

        // 只重跑缺失的 call-2，恰好一次
        verify(agentToolExecuteService, times(1)).execute(any());
        verify(runService).safeMarkCompleted(runId);
        // 应存在一条 reused=true 的工具复用事件
        ArgumentCaptor<AgentChatStep> captor = ArgumentCaptor.forClass(AgentChatStep.class);
        verify(stepMapper, atLeastOnce()).insert(captor.capture());
        assertThat(captor.getAllValues()).anyMatch(step ->
                step.getPayloadJson() != null && step.getPayloadJson().contains("reused"));
    }

    /** 给定乐观锁抢占失败（已被续跑/超次数/过期），续跑应拒绝并返回不可续跑。 */
    @Test
    void resumeRejectsWhenNotAcquirable() {
        String runId = "run-3";
        when(currentUserService.getUserId()).thenReturn(100L);
        when(runService.findByRunId(runId)).thenReturn(run(runId, "FAILED", "SUMMARY", 100L, 3));
        when(runService.tryAcquireForResume(runId)).thenReturn(false);

        assertThatThrownBy(() -> streamService.resumeStream(runId))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.RUN_NOT_RESUMABLE);
        // 抢占被调用但返回 false，因而拒绝续跑
        verify(runService).tryAcquireForResume(runId);
    }

    /** 给定 WAITING_USER 终态，续跑应拒绝并提示走澄清流程。 */
    @Test
    void resumeRejectsWaitingUserRun() {
        String runId = "run-4";
        when(currentUserService.getUserId()).thenReturn(100L);
        when(runService.findByRunId(runId)).thenReturn(run(runId, "WAITING_USER", "TOOL", 100L, 1));

        assertThatThrownBy(() -> streamService.resumeStream(runId))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.RUN_NOT_RESUMABLE);
        verify(runService, never()).tryAcquireForResume(anyString());
    }

    /** 给定 run 仍在内存中执行，续跑应拒绝并提示改用重连。 */
    @Test
    void resumeRejectsActiveRun() {
        String runId = "run-5";
        when(currentUserService.getUserId()).thenReturn(100L);
        when(runService.findByRunId(runId)).thenReturn(run(runId, "RUNNING", "TOOL", 100L, 1));
        Mockito.doReturn(true).when(registry).isActive(runId);

        assertThatThrownBy(() -> streamService.resumeStream(runId))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.RUN_NOT_RESUMABLE);
    }

    /** 给定 run 属于其他用户，续跑应拒绝访问。 */
    @Test
    void resumeRejectsOtherUsersRun() {
        String runId = "run-6";
        when(currentUserService.getUserId()).thenReturn(200L);
        when(runService.findByRunId(runId)).thenReturn(run(runId, "FAILED", "SUMMARY", 100L, 1));

        assertThatThrownBy(() -> streamService.resumeStream(runId))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    /** 给定 run 不存在，续跑应返回参数错误。 */
    @Test
    void resumeRejectsMissingRun() {
        String runId = "run-7";
        when(currentUserService.getUserId()).thenReturn(100L);
        when(runService.findByRunId(runId)).thenReturn(null);

        assertThatThrownBy(() -> streamService.resumeStream(runId))
                .isInstanceOf(BusinessException.class);
    }

    /** 给定 run 表残留 RUNNING 但内存已无（服务重启），续跑应先标记僵尸中断再按 FAILED 续跑。 */
    @Test
    void zombieRunningRunIsMarkedInterrupted() {
        String runId = "run-8";
        when(currentUserService.getUserId()).thenReturn(100L);
        AgentChatRun running = run(runId, "RUNNING", "ANSWER", 100L, 1);
        AgentChatRun failed = run(runId, "FAILED", "ANSWER", 100L, 2);
        failed.setFinalAnswer("已生成的最终答案");
        // 第一次读到 RUNNING，僵尸标记后重读得到 FAILED
        when(runService.findByRunId(runId)).thenReturn(running, failed, failed);
        when(runService.markInterruptedIfZombie(runId)).thenReturn(true);
        when(runService.tryAcquireForResume(runId)).thenReturn(true);
        when(agentConversationService.loadHistoryForResume(eq(100L), anyString(), any()))
                .thenReturn(List.<ConversationMessage>of());

        streamService.resumeStream(runId);

        verify(runService).markInterruptedIfZombie(runId);
        verify(runService).safeMarkCompleted(runId);
    }

    // ---- 辅助构造 ----

    private List<String> capturedEventTypes() {
        ArgumentCaptor<AgentChatStep> captor = ArgumentCaptor.forClass(AgentChatStep.class);
        verify(stepMapper, atLeastOnce()).insert(captor.capture());
        return captor.getAllValues().stream().map(AgentChatStep::getEventType).toList();
    }

    private AgentChatRun run(String runId, String status, String phase, Long userId, int attempt) {
        AgentChatRun run = new AgentChatRun();
        run.setRunId(runId);
        run.setSessionId("conv-" + runId);
        run.setUserId(userId);
        run.setUserMessage("查一下运营情况");
        run.setStatus(status);
        run.setPhase(phase);
        run.setAttempt(attempt);
        return run;
    }

    private AgentToolLog toolLog(String toolCallId, String toolName) {
        AgentToolLog log = new AgentToolLog();
        log.setToolCallId(toolCallId);
        log.setToolName(toolName);
        log.setExecuteStatus("SUCCESS");
        return log;
    }

    private AgentToolExecuteResult successResult(String toolName) {
        AgentToolExecuteResult result = new AgentToolExecuteResult();
        result.setToolName(toolName);
        result.setSuccess(true);
        result.setNeedClarification(false);
        result.setMessage("工具执行成功");
        return result;
    }

    /** 同线程执行器：让 processResume 在当前线程同步跑完。 */
    private static final class InlineAsyncTaskExecutor implements AsyncTaskExecutor {
        @Override
        public void execute(Runnable task, long startTimeout) {
            task.run();
        }

        @Override
        public Future<?> submit(Runnable task) {
            task.run();
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public <T> Future<T> submit(java.util.concurrent.Callable<T> task) {
            try {
                return CompletableFuture.completedFuture(task.call());
            } catch (Exception exception) {
                CompletableFuture<T> future = new CompletableFuture<>();
                future.completeExceptionally(exception);
                return future;
            }
        }

        @Override
        public void execute(Runnable task) {
            task.run();
        }
    }
}
