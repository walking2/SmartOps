package com.smartops.agent.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class VegetableNormalizeResultDTO {

    /**
     * 用户原始输入
     */
    private String originalName;

    /**
     * 标准化状态：
     * MATCHED：唯一匹配
     * AMBIGUOUS：存在多个候选
     * NOT_FOUND：未找到
     */
    private String normalizeStatus;

    /**
     * 唯一匹配到的标准菜品名称
     */
    private String standardName;

    /**
     * 多候选列表
     */
    private List<VegetableAliasDTO> candidates = new ArrayList<>();

    /**
     * 提示信息
     */
    private String message;
}