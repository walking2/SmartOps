package com.smartops.agent.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class StockQueryResultDTO {
    private String conversationId;


    /**
     * 用户原始输入的菜品名称
     */
    private String originalName;

    /**
     * 标准菜品名称
     */
    private String standardName;

    /**
     * 标准化状态：
     * MATCHED：唯一匹配
     * AMBIGUOUS：存在多个候选
     * NOT_FOUND：未找到
     */
    private String normalizeStatus;

    /**
     * 当前库存信息
     */
    private CurrentStockDTO stock;

    /**
     * 多候选列表
     */
    private List<VegetableAliasDTO> candidates = new ArrayList<>();

    /**
     * 提示信息
     */
    private String message;

    /**
     *是否需要确认  默认不需要
     */
    private boolean needConfirm=false;
}
