package com.smartops.agent.mapper;

import com.smartops.agent.dto.VegetableAliasDTO;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 菜品别名查询 Mapper，SQL 定义在 resources/mapper/VegetableAliasMapper.xml 中。
 * 基于 vegetable_alias 表将用户口语化的菜品别名映射为标准菜品名称。
 */
public interface VegetableAliasMapper {

    /**
     * 根据别名查询标准菜品候选
     */
    List<VegetableAliasDTO> queryActiveAliasByAliasName(@Param("aliasName") String aliasName);
}