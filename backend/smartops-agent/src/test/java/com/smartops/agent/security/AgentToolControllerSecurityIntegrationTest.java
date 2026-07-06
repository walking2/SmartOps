package com.smartops.agent.security;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.agent.AgentToolExecutor;
import com.smartops.agent.agent.AgentToolRegistry;
import com.smartops.agent.common.GlobalExceptionHandler;
import com.smartops.agent.controller.AgentToolController;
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

import java.util.Map;

import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AgentToolController.class)
@Import({
        SecurityConfig.class,
        SecurityErrorHandler.class,
        GlobalExceptionHandler.class,
        CurrentUserService.class,
        AgentToolExecuteService.class
})
@ContextConfiguration(classes = {
        AgentToolController.class,
        SecurityConfig.class,
        SecurityErrorHandler.class,
        GlobalExceptionHandler.class,
        CurrentUserService.class,
        AgentToolExecuteService.class
})
/**
 * AgentToolController 手动执行工具接口的安全集成测试（WebMvcTest + Spring Security）：
 * 验证手动触发工具执行时的权限校验，无权限时不落日志、不执行工具。
 */
class AgentToolControllerSecurityIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @MockitoBean private AgentToolRegistry agentToolRegistry;
    @MockitoBean private AgentToolLogService agentToolLogService;
    @MockitoBean private SystemUserDetailsService systemUserDetailsService;
    @MockitoBean private AgentToolExecutor executor;

    /** 给定用户缺少工具权限，当手动执行工具时，应返回 403，且不记录日志也不真正执行工具。 */
    @Test
    void manualToolExecuteReturns403WhenPermissionMissing() throws Exception {
        mockTool(PermissionCodes.TOOL_STOCK_QUERY);

        mockMvc.perform(post("/api/agent/tools/execute")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toolName":"query_current_stock","params":{"vegetableName":"cabbage"}}
                                """)
                        .with(jwt().jwt(jwt -> jwt.subject("100"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verifyNoInteractions(agentToolLogService);
        verify(executor, never()).execute(anyMap());
    }

    /** 给定用户持有工具权限，当手动执行工具时，应成功执行并返回工具名与执行结果。 */
    @Test
    void manualToolExecuteSucceedsWhenPermissionGranted() throws Exception {
        mockTool(PermissionCodes.TOOL_STOCK_QUERY);
        when(executor.execute(anyMap())).thenReturn(Map.of("ok", true));

        mockMvc.perform(post("/api/agent/tools/execute")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toolName":"query_current_stock","params":{"vegetableName":"cabbage"}}
                                """)
                        .with(jwt().jwt(jwt -> jwt.subject("100"))
                                .authorities(new SimpleGrantedAuthority(PermissionCodes.TOOL_STOCK_QUERY))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.success").value(true))
                .andExpect(jsonPath("$.data.toolName").value("query_current_stock"));

        verify(executor).execute(anyMap());
    }

    /** mock 库存查询工具：在注册表中登记该工具并声明指定的权限码。 */
    private void mockTool(String permissionCode) {
        AgentToolDefinition definition = new AgentToolDefinition();
        definition.setToolName("query_current_stock");
        definition.setPermissionCode(permissionCode);
        when(agentToolRegistry.getExecutor("query_current_stock")).thenReturn(executor);
        when(executor.getDefinition()).thenReturn(definition);
    }
}
