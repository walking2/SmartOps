package com.smartops.agent.security;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.agent.AgentToolExecutor;
import com.smartops.agent.agent.AgentToolRegistry;
import com.smartops.agent.agent.client.LlmClient;
import com.smartops.agent.common.GlobalExceptionHandler;
import com.smartops.agent.controller.AgentChatController;
import com.smartops.agent.dto.LlmChatResponse;
import com.smartops.agent.dto.LlmToolCall;
import com.smartops.agent.service.AgentChatService;
import com.smartops.agent.service.AgentChatStreamService;
import com.smartops.agent.service.AgentClarificationService;
import com.smartops.agent.service.AgentConversationService;
import com.smartops.agent.service.AgentToolExecuteService;
import com.smartops.agent.service.AgentToolLogService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AgentChatController.class)
@Import({
        SecurityConfig.class,
        SecurityErrorHandler.class,
        GlobalExceptionHandler.class,
        CurrentUserService.class,
        AgentToolExecuteService.class,
        AgentChatService.class
})
@ContextConfiguration(classes = {
        AgentChatController.class,
        SecurityConfig.class,
        SecurityErrorHandler.class,
        GlobalExceptionHandler.class,
        CurrentUserService.class,
        AgentToolExecuteService.class,
        AgentChatService.class
})
/**
 * AgentChatController 对话接口的安全集成测试（WebMvcTest + Spring Security）：
 * 验证 Agent 调用工具时按工具声明的权限码做鉴权，权限不足拒绝、权限满足放行。
 */
class AgentChatControllerSecurityIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @MockitoBean private AgentToolRegistry agentToolRegistry;
    @MockitoBean private AgentToolLogService agentToolLogService;
    @MockitoBean private SystemUserDetailsService systemUserDetailsService;
    @MockitoBean private LlmClient llmClient;
    @MockitoBean private AgentClarificationService agentClarificationService;
    @MockitoBean private AgentConversationService agentConversationService;
    @MockitoBean private AgentToolExecutor executor;
    @MockitoBean private AgentChatStreamService agentChatStreamService;

    /** 给定用户缺少工具所需权限，当对话触发工具调用时，应返回 403 与 FORBIDDEN 错误码。 */
    @Test
    void chatReturns403WhenToolPermissionMissing() throws Exception {
        mockChatToolFlow();

        mockMvc.perform(post("/api/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":"check stock"}
                                """)
                        .with(jwt().jwt(jwt -> jwt.subject("100"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    /** 给定用户持有工具所需权限，当对话触发工具调用时，应执行工具并返回 LLM 总结后的回答。 */
    @Test
    void chatCanCompleteToolCallWhenPermissionGranted() throws Exception {
        mockChatToolFlow();
        when(executor.execute(anyMap())).thenReturn(Map.of("inventory", 12));
        when(llmClient.summarizeToolResult(anyString(), anyList(), anyList(), anyList()))
                .thenReturn("stock is 12");

        mockMvc.perform(post("/api/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":"check stock"}
                                """)
                        .with(jwt().jwt(jwt -> jwt.subject("100"))
                                .authorities(new SimpleGrantedAuthority(PermissionCodes.TOOL_STOCK_QUERY))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.answer").value("stock is 12"));

        verify(executor).execute(anyMap());
    }

    /** mock 一次完整的"LLM 决策调用库存查询工具"流程：注册工具定义并让 LLM 返回对应的工具调用。 */
    private void mockChatToolFlow() {
        AgentToolDefinition definition = new AgentToolDefinition();
        definition.setToolName("query_current_stock");
        definition.setPermissionCode(PermissionCodes.TOOL_STOCK_QUERY);
        LlmToolCall toolCall = new LlmToolCall("call-1", "query_current_stock",
                Map.of("vegetableName", "cabbage"));

        when(agentConversationService.beginTurn(any(), anyString(), anyString())).thenReturn(List.of());
        when(agentToolRegistry.getAvailableTools()).thenReturn(List.of(definition));
        when(llmClient.chatWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new LlmChatResponse(true, List.of(toolCall), null));
        when(agentToolRegistry.getExecutor("query_current_stock")).thenReturn(executor);
        when(executor.getDefinition()).thenReturn(definition);
    }
}
