package com.smartops.agent.domain;

import lombok.Data;

/**
 * 系统用户实体，对应数据库表 sys_user。
 * 用于登录认证及 RBAC 权限体系中的用户信息。
 */
@Data
public class SystemUser {
    /** 用户主键 ID（自增） */
    private Long id;
    /** 登录账号 */
    private String username;
    /** 密码加密值 */
    private String passwordHash;
    /** 真实姓名 */
    private String realName;
    /** 所属部门：warehouse/finance/purchase/admin */
    private String department;
    /** 账号状态：ACTIVE/DISABLED */
    private String status;
}
