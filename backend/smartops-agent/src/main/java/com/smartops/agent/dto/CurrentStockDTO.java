package com.smartops.agent.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 单个菜品的当前库存信息（响应体/中间结构），
 * 用于库存查询工具链路，随 StockQueryResultDTO 返回给 Agent 和前端。
 */
@Data
public class CurrentStockDTO {

    /**
     * 菜品名称
     */
    private String vegetableName;

    /**
     * 入库总数量
     */
    private BigDecimal totalInQuantity;

    /**
     * 出库总数量
     */
    private BigDecimal totalOutQuantity;

    /**
     * 损耗总数量
     */
    private BigDecimal totalLossQuantity;

    /**
     * 退货总数量
     */
    private BigDecimal totalReturnQuantity;

    /**
     * 当前库存数量
     */
    private BigDecimal currentQuantity;
}