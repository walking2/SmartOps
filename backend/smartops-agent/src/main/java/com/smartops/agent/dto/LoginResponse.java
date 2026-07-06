package com.smartops.agent.dto;

import java.time.Instant;
import java.util.List;

/**
 * 登录接口响应体，登录成功后返回访问令牌及当前用户的基本信息、角色与权限
 * （AuthController 登录链路）。
 *
 * @param accessToken 访问令牌（JWT），后续请求放在 Authorization 头中携带
 * @param tokenType   令牌类型，固定为 Bearer
 * @param expiresAt   令牌过期时间（UTC 时刻）
 * @param userId      用户 ID
 * @param username    登录用户名
 * @param realName    用户真实姓名
 * @param department  所属部门
 * @param roles       角色编码列表
 * @param permissions 权限编码列表
 */
public record LoginResponse(String accessToken, String tokenType, Instant expiresAt,
                            Long userId, String username, String realName,
                            String department, List<String> roles,
                            List<String> permissions) { }
