package com.smartops.agent.security;

import com.smartops.agent.domain.SystemUser;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Spring Security 使用的登录用户快照。
 * 将数据库用户、角色和权限统一转换成 UserDetails 与 GrantedAuthority。
 */
public class SystemUserPrincipal implements UserDetails {
    /** 系统用户 ID，签发 JWT 时写入 subject */
    private final Long userId;
    /** 登录用户名 */
    private final String username;
    /** 数据库中的密码哈希，仅供认证比对 */
    private final String password;
    /** 用户真实姓名 */
    private final String realName;
    /** 所属部门 */
    private final String department;
    /** 账号是否启用（状态为 ACTIVE） */
    private final boolean enabled;
    /** 角色码列表 */
    private final List<String> roles;
    /** 权限码列表 */
    private final List<String> permissions;
    /** 转换后的 Spring Security 权限集合（角色加 ROLE_ 前缀 + 原始权限码） */
    private final Set<GrantedAuthority> authorities;

    /** 构建一次登录认证所需的用户、角色和权限快照。 */
    public SystemUserPrincipal(SystemUser user, List<String> roles, List<String> permissions) {
        this.userId = user.getId();
        this.username = user.getUsername();
        this.password = user.getPasswordHash();
        this.realName = user.getRealName();
        this.department = user.getDepartment();
        this.enabled = "ACTIVE".equals(user.getStatus());
        this.roles = List.copyOf(roles);
        this.permissions = List.copyOf(permissions);
        this.authorities = new LinkedHashSet<>();
        roles.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
        permissions.forEach(permission -> authorities.add(new SimpleGrantedAuthority(permission)));
    }

    /** @return 系统用户 ID */
    public Long getUserId() { return userId; }
    /** @return 真实姓名 */
    public String getRealName() { return realName; }
    /** @return 所属部门 */
    public String getDepartment() { return department; }
    /** @return 角色码列表 */
    public List<String> getRoles() { return roles; }
    /** @return 权限码列表 */
    public List<String> getPermissions() { return permissions; }

    @Override public Collection<? extends GrantedAuthority> getAuthorities() { return authorities; }
    @Override public String getPassword() { return password; }
    @Override public String getUsername() { return username; }
    @Override public boolean isEnabled() { return enabled; }
}
