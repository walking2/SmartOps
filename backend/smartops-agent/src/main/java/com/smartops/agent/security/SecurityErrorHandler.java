package com.smartops.agent.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartops.agent.common.ApiResponse;
import com.smartops.agent.common.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** 将认证失败和权限不足统一转换为项目标准 JSON 响应。 */
@Component
@RequiredArgsConstructor
public class SecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {
    /** JSON 序列化器，输出统一响应体 */
    private final ObjectMapper objectMapper;

    /**
     * 认证失败入口（未登录或 Token 无效），返回 401 统一 JSON。
     *
     * @param request   当前请求
     * @param response  当前响应
     * @param exception 认证异常
     * @throws IOException 写响应失败时抛出
     */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException exception) throws IOException {
        write(response, ErrorCode.UNAUTHORIZED);
    }

    /**
     * 权限不足处理（已登录但无接口权限），返回 403 统一 JSON。
     *
     * @param request   当前请求
     * @param response  当前响应
     * @param exception 拒绝访问异常
     * @throws IOException 写响应失败时抛出
     */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException exception) throws IOException {
        write(response, ErrorCode.FORBIDDEN);
    }

    /**
     * 按错误码写出项目标准 ApiResponse JSON。
     */
    private void write(HttpServletResponse response, ErrorCode code) throws IOException {
        response.setStatus(code.getHttpStatus().value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(),
                ApiResponse.fail(code, code.getDefaultMessage()));
    }
}
