package com.smartops.agent.service;

import com.smartops.agent.agent.AgentToolRegistry;
import com.smartops.agent.agent.client.LlmClient;
import com.smartops.agent.deepseek.dto.LlmToolResult;
import com.smartops.agent.dto.*;
import com.smartops.agent.knowledge.dto.KnowledgeSearchResult;
import com.smartops.agent.knowledge.dto.KnowledgeSourceDTO;
import com.smartops.agent.security.CurrentUserService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * AgentChatService 对话编排服务的单元测试：验证工具调用结果的知识来源回填与直接回答两条路径。
 */
class AgentChatServiceTest {

    /** 给定 LLM 决定调用知识库工具且检索返回来源，当发起对话时，最终回答应携带知识来源列表且无需澄清。 */
    @Test
    void returnsKnowledgeSourcesWithFinalAnswer() {
        AgentToolRegistry registry = mock(AgentToolRegistry.class);
        AgentToolExecuteService executeService = mock(AgentToolExecuteService.class);
        LlmClient llmClient = mock(LlmClient.class);
        AgentClarificationService clarificationService = mock(AgentClarificationService.class);
        AgentConversationService conversationService = mock(AgentConversationService.class);
        CurrentUserService currentUserService = mock(CurrentUserService.class);
        when(currentUserService.getUserId()).thenReturn(100L);
        when(conversationService.beginTurn(anyLong(), anyString(), anyString())).thenReturn(List.of());
        AgentChatService service = new AgentChatService(
                registry, executeService, llmClient, clarificationService,
                conversationService, currentUserService);

        LlmToolCall call = new LlmToolCall();
        call.setToolCallId("call-1");
        call.setToolName("query_knowledge_base");
        call.setArguments(Map.of("keyword", "receiving"));
        when(registry.getAvailableTools()).thenReturn(List.of());
        when(llmClient.chatWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new LlmChatResponse(true, List.of(call), null));

        KnowledgeSourceDTO source = new KnowledgeSourceDTO();
        source.setReference(Character.toString((char) 0x6765) + (char) 0x6e90 + 1);
        source.setDocumentId(10L);
        source.setChunkId(20L);
        KnowledgeSearchResult searchResult = new KnowledgeSearchResult();
        searchResult.setSources(List.of(source));
        AgentToolExecuteResult execution = new AgentToolExecuteResult();
        execution.setSuccess(true);
        execution.setResult(searchResult);
        when(executeService.execute(any())).thenReturn(execution);
        when(llmClient.summarizeToolResult(anyString(), anyList(), anyList(), anyList()))
                .thenReturn("answer");

        AgentChatRequest request = new AgentChatRequest();
        request.setMessage("question");
        AgentChatResponse response = service.chat(request);

        assertEquals("answer", response.getAnswer());
        assertEquals(1, response.getSources().size());
        assertEquals(20L, response.getSources().get(0).getChunkId());
        assertFalse(response.isNeedClarification());
    }

    /** 给定 LLM 直接给出回答而未调用工具，当发起对话时，应返回直接回答、来源列表为空且不触发工具执行。 */
    @Test
    void directAnswerHasNoKnowledgeSources() {
        AgentToolRegistry registry = mock(AgentToolRegistry.class);
        AgentToolExecuteService executeService = mock(AgentToolExecuteService.class);
        LlmClient llmClient = mock(LlmClient.class);
        AgentClarificationService clarificationService = mock(AgentClarificationService.class);
        AgentConversationService conversationService = mock(AgentConversationService.class);
        CurrentUserService currentUserService = mock(CurrentUserService.class);
        when(currentUserService.getUserId()).thenReturn(100L);
        when(conversationService.beginTurn(anyLong(), anyString(), anyString())).thenReturn(List.of());
        AgentChatService service = new AgentChatService(
                registry, executeService, llmClient, clarificationService,
                conversationService, currentUserService);
        when(registry.getAvailableTools()).thenReturn(List.of());
        when(llmClient.chatWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new LlmChatResponse(false, null, "direct"));

        AgentChatRequest request = new AgentChatRequest();
        request.setMessage("hello");
        AgentChatResponse response = service.chat(request);

        assertEquals("direct", response.getAnswer());
        assertTrue(response.getSources().isEmpty());
        verifyNoInteractions(executeService);
    }
}