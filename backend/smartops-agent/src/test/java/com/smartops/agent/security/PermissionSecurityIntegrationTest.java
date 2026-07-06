package com.smartops.agent.security;

import com.smartops.agent.controller.StockController;
import com.smartops.agent.service.StockService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(StockController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class})
@ContextConfiguration(classes = {StockController.class, SecurityConfig.class, SecurityErrorHandler.class})
/**
 * 接口权限体系的安全集成测试（以 StockController 为例）：
 * 验证未认证返回 401、已认证无权限返回 403、持有权限可正常访问的三级安全策略。
 */
class PermissionSecurityIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @MockitoBean private StockService stockService;
    @MockitoBean private SystemUserDetailsService systemUserDetailsService;

    /** 给定未携带任何凭证的请求，当访问受保护接口时，应返回 401 且不触达业务服务。 */
    @Test
    void unauthenticatedRequestReturns401() throws Exception {
        mockMvc.perform(get("/api/stock/current"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(stockService);
    }

    /** 给定已认证但无对应权限的用户，当访问受保护接口时，应返回 403 且不触达业务服务。 */
    @Test
    void authenticatedUserWithoutPermissionReturns403() throws Exception {
        mockMvc.perform(get("/api/stock/current").with(jwt()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verifyNoInteractions(stockService);
    }

    /** 给定持有 tool.stock.query 权限的用户，当访问库存接口时，应返回 SUCCESS 并调用业务服务。 */
    @Test
    void authenticatedUserWithPermissionCanAccess() throws Exception {
        when(stockService.queryCurrentStock()).thenReturn(List.of());
        mockMvc.perform(get("/api/stock/current").with(jwt().authorities(
                        new SimpleGrantedAuthority("tool.stock.query"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"));
        verify(stockService).queryCurrentStock();
    }
}