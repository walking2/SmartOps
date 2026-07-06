package com.smartops.agent.mapper;

import com.smartops.agent.domain.SystemUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 登录认证所需的用户、角色和权限查询。SQL 定义在 resources/mapper/AuthMapper.xml 中。 */
@Mapper
public interface AuthMapper {
    /** 按登录账号查询系统用户，不存在时返回 null。 */
    SystemUser selectUserByUsername(@Param("username") String username);

    /** 查询用户拥有的角色编码列表。 */
    List<String> selectRoleCodes(@Param("userId") Long userId);

    /** 查询用户经角色关联到的权限编码列表。 */
    List<String> selectPermissionCodes(@Param("userId") Long userId);
}
