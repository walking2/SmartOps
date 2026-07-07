package com.smartops.agent.controller;

import com.smartops.agent.common.GlobalExceptionHandler;
import com.smartops.agent.dto.AgentSessionSummaryDTO;
import com.smartops.agent.security.CurrentUserService;
import com.smartops.agent.security.SecurityConfig;
import com.smartops.agent.security.SecurityErrorHandler;
import com.smartops.agent.security.SystemUserDetailsService;
import com.smartops.agent.service.AgentChatService;
import com.smartops.agent.service.AgentChatStreamService;
import com.smartops.agent.service.AgentConversationService;
import org.junit.jupiter.api.Test;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AgentChatController.class)
@Import({
        SecurityConfig.class,
        SecurityErrorHandler.class,
        GlobalExceptionHandler.class,
        CurrentUserService.class
})
@ContextConfiguration(classes = {
        AgentChatController.class,
        SecurityConfig.class,
        SecurityErrorHandler.class,
        GlobalExceptionHandler.class,
        CurrentUserService.class
})
/**
 * AgentChatController 流式对话接口的 Web 层集成测试（WebMvcTest）：
 * 覆盖 SSE 发起、断线重连与取消三个流式端点的请求处理行为。
 */
class AgentChatControllerStreamTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AgentChatService agentChatService;

    @MockitoBean
    private AgentChatStreamService agentChatStreamService;

    @MockitoBean
    private AgentConversationService agentConversationService;

    @MockitoBean
    private SystemUserDetailsService systemUserDetailsService;

    /** 给定已认证用户发起流式对话请求，当调用 POST /stream 接口时，应启动异步 SSE 请求并委托流式服务处理。 */
    @Test
    void streamChatShouldStartAsyncSseRequest() throws Exception {
        when(agentChatStreamService.startStream(any()))
                .thenReturn(new SseEmitter(0L));

        mockMvc.perform(post("/api/agent/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":"帮我查库存"}
                                """)
                        .with(jwt().jwt(jwt -> jwt.subject("100"))))
                .andExpect(request().asyncStarted());

        verify(agentChatStreamService).startStream(any());
    }

    /** 给定带 Last-Event-ID 头的重连请求，当访问指定 runId 的流式接口时，应启动异步 SSE 并按事件号续传。 */
    @Test
    void reconnectStreamShouldStartAsyncSseRequest() throws Exception {
        when(agentChatStreamService.reconnect("run-1", "12", null))
                .thenReturn(new SseEmitter(0L));

        mockMvc.perform(get("/api/agent/chat/stream/run-1")
                        .header("Last-Event-ID", "12")
                        .with(jwt().jwt(jwt -> jwt.subject("100"))))
                .andExpect(request().asyncStarted());

        verify(agentChatStreamService).reconnect("run-1", "12", null);
    }

    /** 给定进行中的流式会话，当调用取消接口时，应返回 SUCCESS 及包含 runId 与取消标记的响应体。 */
    @Test
    void cancelStreamShouldReturnAcceptedPayload() throws Exception {
        when(agentChatStreamService.cancel("run-1")).thenReturn(true);

        mockMvc.perform(post("/api/agent/chat/stream/run-1/cancel")
                        .with(jwt().jwt(jwt -> jwt.subject("100"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.runId").value("run-1"))
                .andExpect(jsonPath("$.data.cancelRequested").value(true));
    }

    /** 给定已认证用户，当查询会话列表时，应返回该用户的会话摘要。 */
    @Test
    void listSessionsShouldReturnUserSessions() throws Exception {
        AgentSessionSummaryDTO summary = new AgentSessionSummaryDTO();
        summary.setSessionId("sess-1");
        summary.setTitle("库存问题");
        when(agentConversationService.listSessions(100L)).thenReturn(List.of(summary));

        mockMvc.perform(get("/api/agent/sessions")
                        .with(jwt().jwt(jwt -> jwt.subject("100"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data[0].sessionId").value("sess-1"))
                .andExpect(jsonPath("$.data[0].title").value("库存问题"));

        verify(agentConversationService).listSessions(100L);
    }

    /** 给定已认证用户，当删除会话时，应委托软删除并返回删除结果。 */
    @Test
    void deleteSessionShouldReturnDeletedPayload() throws Exception {
        mockMvc.perform(delete("/api/agent/sessions/sess-1")
                        .with(jwt().jwt(jwt -> jwt.subject("100"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.sessionId").value("sess-1"))
                .andExpect(jsonPath("$.data.deleted").value(true));

        verify(agentConversationService).deleteSession(100L, "sess-1");
    }
}
