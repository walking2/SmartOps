package com.smartops.agent.controller;

import com.smartops.agent.common.ApiResponse;
import com.smartops.agent.dto.LoginRequest;
import com.smartops.agent.dto.LoginResponse;
import com.smartops.agent.security.JwtService;
import com.smartops.agent.security.SystemUserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 用户名密码登录入口；认证成功后返回短期 Access Token。 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    /** Spring Security 认证管理器，负责账号状态与密码校验。 */
    private final AuthenticationManager authenticationManager;

    /** JWT 服务，认证成功后签发 Access Token。 */
    private final JwtService jwtService;

    /**
     * 登录接口。
     *
     * AuthenticationManager 校验账号状态和 BCrypt 密码，成功后才允许签发 JWT。
     *
     * @param request 登录请求（用户名 + 密码）
     * @return 登录结果：Access Token、过期时间及用户基本信息（角色、权限等）
     */
    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        var authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(
                        request.username(), request.password()));
        SystemUserPrincipal principal = (SystemUserPrincipal) authentication.getPrincipal();
        JwtService.IssuedToken token = jwtService.issue(principal);
        return ApiResponse.success(new LoginResponse(
                token.value(), "Bearer", token.expiresAt(), principal.getUserId(),
                principal.getUsername(), principal.getRealName(), principal.getDepartment(),
                principal.getRoles(), principal.getPermissions()));
    }
}
