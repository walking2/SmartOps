package com.smartops.agent.security;

import com.smartops.agent.domain.SystemUser;
import com.smartops.agent.mapper.AuthMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** 供 DaoAuthenticationProvider 调用，从 RBAC 表加载用户及其权限。 */
@Service
@RequiredArgsConstructor
public class SystemUserDetailsService implements UserDetailsService {
    /** 认证相关数据访问，查询用户、角色码和权限码 */
    private final AuthMapper authMapper;

    /**
     * 按用户名加载用户及其角色、权限，供登录认证使用。
     *
     * @param username 登录用户名
     * @return 包含角色和权限的登录用户快照
     * @throws UsernameNotFoundException 用户不存在时抛出
     */
    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        SystemUser user = authMapper.selectUserByUsername(username);
        if (user == null) {
            // 统一提示"用户名或密码错误"，不暴露用户是否存在，防止账号枚举
            throw new UsernameNotFoundException("Invalid username or password");
        }
        return new SystemUserPrincipal(user,
                authMapper.selectRoleCodes(user.getId()),
                authMapper.selectPermissionCodes(user.getId()));
    }
}
