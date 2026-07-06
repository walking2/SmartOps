package com.smartops.agent.purchase.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 采购汇总查询结果 DTO。
 *
 * 作用：
 * 1. 作为 query_purchase_summary 工具的最终返回结果。
 * 2. 包含查询时间范围、查询菜品、总采购笔数、总数量、总金额、明细列表。
 */
@Data
public class PurchaseSummaryResult {

    /**
     * 查询开始时间。
     */
    private LocalDateTime startTime;

    /**
     * 查询结束时间。
     */
    private LocalDateTime endTime;

    /**
     * 查询菜品名称。
     *
     * 如果用户没有指定具体菜品，这里可以为空。
     */
    private String vegetableName;

    /**
     * 总采购记录数。
     */
    private Integer totalRecordCount;

    /**
     * 总采购数量。
     */
    private BigDecimal totalQuantity;

    /**
     * 总采购金额。
     */
    private BigDecimal totalAmount;

    /**
     * 菜品采购汇总明细。
     */
    private List<PurchaseSummaryItem> items;
}