package com.smartops.agent.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 登录接口请求体，用于用户名密码认证链路（AuthController 登录接口）。
 *
 * @param username 登录用户名，不能为空
 * @param password 登录密码（明文提交，服务端校验后签发令牌），不能为空
 */
public record LoginRequest(@NotBlank String username, @NotBlank String password) { }
