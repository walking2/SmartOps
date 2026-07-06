package com.smartops.agent.dto;

import lombok.Data;

/**
 * 菜品别名信息（中间结构/响应体），用于菜品名称标准化链路：
 * 作为多候选列表项返回，供用户在名称歧义时选择确认。
 */
@Data
public class VegetableAliasDTO {

    /**
     * 标准菜品名称
     */
    private String standardName;

    /**
     * 用户输入的别名
     */
    private String aliasName;

    /**
     * 菜品分类
     */
    private String category;

    /**
     * 默认单位
     */
    private String defaultUnit;

    /**
     * 是否主名称：0否，1是
     */
    private Integer isPrimary;
}