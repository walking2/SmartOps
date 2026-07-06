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
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean granted = authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(permissionCode::equals);
        if (!granted) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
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
