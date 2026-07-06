package com.smartops.agent.security;

import com.smartops.agent.domain.SystemUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import javax.crypto.SecretKey;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * JwtService 及相关安全组件的单元测试：验证 JWT 的签发、解码与当前用户信息的读取链路。
 */
class JwtSecurityServiceTest {
    /** 每个用例结束后清理安全上下文，避免认证信息在用例间泄漏。 */
    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    /** 给定系统用户主体，当签发 JWT 并解码放入安全上下文后，应能读回用户 ID、角色与权限声明，且过期时间晚于签发时间。 */
    @Test
    void issuesTokenAndReadsAuthenticatedUserId() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret("test-secret-with-at-least-thirty-two-bytes");
        SecurityConfig config = new SecurityConfig();
        SecretKey key = config.jwtSecretKey(properties);
        JwtService jwtService = new JwtService(config.jwtEncoder(key), properties);

        SystemUser user = new SystemUser();
        user.setId(42L);
        user.setUsername("warehouse01");
        user.setPasswordHash("unused");
        user.setRealName("Warehouse User");
        user.setDepartment("warehouse");
        user.setStatus("ACTIVE");
        SystemUserPrincipal principal = new SystemUserPrincipal(
                user, List.of("warehouse"), List.of("tool.stock.query"));

        JwtService.IssuedToken issued = jwtService.issue(principal);
        Jwt jwt = config.jwtDecoder(key, properties).decode(issued.value());
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));

        assertEquals(42L, new CurrentUserService().getUserId());
        assertEquals(List.of("warehouse"), jwt.getClaimAsStringList("roles"));
        assertEquals(List.of("tool.stock.query"), jwt.getClaimAsStringList("permissions"));
        assertTrue(issued.expiresAt().isAfter(jwt.getIssuedAt()));
    }
}
