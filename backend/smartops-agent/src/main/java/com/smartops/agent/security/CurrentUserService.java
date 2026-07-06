package com.smartops.agent.security;

import com.smartops.agent.common.BusinessException;
import com.smartops.agent.common.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.util.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 当前登录用户访问器。
 *
 * <p>用户 ID 只来自已经通过服务端验签的 JWT subject，业务接口不得信任
 * 请求体或查询参数中由客户端自行提交的 userId。</p>
 */
@Service
public class CurrentUserService {
    /**
     * 校验当前登录用户是否持有指定权限码，不满足则抛出 FORBIDDEN 业务异常。
     *
     * @param permissionCode 权限码；为空表示该操作无需权限，直接放行
     * @throws BusinessException 未登录或未持有该权限时抛出
     */
    public void requirePermission(String permissionCode) {
        // 权限码为空视为公开操作，不做校验
        if (!StringUtils.hasText(permissionCode)) {
            return;
        }
        if (!hasPermission(permissionCode)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    /**
     * 判断当前登录用户是否持有指定权限码（布尔式，不抛异常）。
     *
     * <p>与 {@link #requirePermission} 的区别：后者不满足即抛 FORBIDDEN 中断链路；
     * 本方法只返回结果，供聚合类操作对多个子权限逐一判断、无权时降级跳过而非整体失败。</p>
     *
     * @param permissionCode 权限码；为空视为无需权限，返回 true
     * @return 持有该权限返回 true，否则 false（含未登录）
     */
    public boolean hasPermission(String permissionCode) {
        // 权限码为空视为公开操作，直接放行
        if (!StringUtils.hasText(permissionCode)) {
            return true;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(permissionCode::equals);
    }

    /**
     * 获取当前登录用户 ID。
     *
     * @return JWT subject 中保存的系统用户 ID
     * @throws BusinessException 未登录、Token 无效或 subject 不是数字时抛出
     */
    public Long getUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        try {
            return Long.valueOf(jwt.getSubject());
        } catch (NumberFormatException exception) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
    }
}
