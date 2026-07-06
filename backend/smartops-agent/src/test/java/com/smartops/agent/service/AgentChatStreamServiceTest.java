package com.smartops.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartops.agent.agent.AgentToolRegistry;
import com.smartops.agent.agent.client.LlmClient;
import com.smartops.agent.common.BusinessException;
import com.smartops.agent.context.PendingToolCallContext;
import com.smartops.agent.domain.AgentChatStep;
import com.smartops.agent.dto.AgentChatRequest;
import com.smartops.agent.dto.ConversationMessage;
import com.smartops.agent.dto.LlmChatResponse;
import com.smartops.agent.mapper.AgentChatStepMapper;
import com.smartops.agent.security.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AgentChatStreamService 流式对话服务的单元测试：
 * 使用同线程执行器同步跑完流式流程，验证事件落库、会话完成回写以及重连时的归属校验。
 */
class AgentChatStreamServiceTest {

    // 以下均为流式服务的 mock 依赖，隔离 LLM、工具与持久层
    private final AgentToolRegistry agentToolRegistry = mock(AgentToolRegistry.class);
    private final AgentToolExecuteService agentToolExecuteService = mock(AgentToolExecuteService.class);
    private final LlmClient llmClient = mock(LlmClient.class);
    private final AgentClarificationService agentClarificationService = mock(AgentClarificationService.class);
    private final AgentConversationService agentConversationService = mock(AgentConversationService.class);
    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final AgentChatStepMapper stepMapper = mock(AgentChatStepMapper.class);

    private AgentChatStreamService streamService;

    /** 构造被测流式服务：注入同线程执行器使异步流程同步完成，并让步骤落库时自动生成递增主键。 */
    @BeforeEach
    void setUp() {
        AgentChatStreamRegistry registry = new AgentChatStreamRegistry(new InlineAsyncTaskExecutor());
        AgentChatStepService stepService = new AgentChatStepService(stepMapper, registry, new ObjectMapper());
        streamService = new AgentChatStreamService(
                agentToolRegistry,
                agentToolExecuteService,
                llmClient,
                agentClarificationService,
                agentConversationService,
                currentUserService,
                registry,
                stepService
        );

        AtomicLong idGenerator = new AtomicLong(1);
        Mockito.doAnswer(invocation -> {
            AgentChatStep step = invocation.getArgument(0);
            step.setId(idGenerator.getAndIncrement());
            return 1;
        }).when(stepMapper).insert(any(AgentChatStep.class));
    }

    /** 给定 LLM 直接给出回答，当发起流式对话时，应完成会话回写并按顺序持久化各阶段 SSE 事件。 */
    @Test
    void startStreamShouldPersistDirectAnswerEventsAndConversation() {
        when(currentUserService.getUserId()).thenReturn(100L);
        when(agentConversationService.beginTurn(eq(100L), anyString(), eq("今天库存怎么样")))
                .thenReturn(List.<ConversationMessage>of());
        when(agentClarificationService.getPendingContext(anyString())).thenReturn((PendingToolCallContext) null);
        when(agentToolRegistry.getAvailableTools()).thenReturn(List.of());
        when(llmClient.chatWithTools(eq("今天库存怎么样"), any(), any()))
                .thenReturn(new LlmChatResponse(false, null, "库存正常，今日无异常。"));

        AgentChatRequest request = new AgentChatRequest();
        request.setMessage("今天库存怎么样");

        SseEmitter emitter = streamService.startStream(request);

        assertThat(emitter).isNotNull();
        verify(agentConversationService).completeTurn(eq(100L), anyString(),
                eq("库存正常，今日无异常。"), eq(List.of()), eq(false));

        ArgumentCaptor<AgentChatStep> captor = ArgumentCaptor.forClass(AgentChatStep.class);
        verify(stepMapper, atLeastOnce()).insert(captor.capture());
        List<String> eventTypes = captor.getAllValues().stream().map(AgentChatStep::getEventType).toList();
        assertThat(eventTypes).contains("run_started", "step", "answer_delta", "answer_completed", "run_completed");
    }

    /** 给定当前用户与流式会话的归属用户不一致，当尝试重连该会话时，应抛出业务异常拒绝访问。 */
    @Test
    void reconnectShouldRejectOtherUsersRun() {
        when(currentUserService.getUserId()).thenReturn(200L);
        when(stepMapper.selectRunUserId("run-1")).thenReturn(100L);

        assertThatThrownBy(() -> streamService.reconnect("run-1", null, 0L))
                .isInstanceOf(BusinessException.class);
    }

    /** 同线程执行器：在当前线程内直接执行任务，让测试中的异步流式逻辑变为同步、结果可立即断言。 */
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
