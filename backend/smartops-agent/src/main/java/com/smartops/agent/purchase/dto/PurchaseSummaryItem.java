package com.smartops.agent.purchase.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 采购汇总明细 DTO。
 *
 * 作用：
 * 1. 用于接收 Mapper 查询出来的采购分组汇总结果。
 * 2. 一个对象代表一个菜品的采购汇总信息。
 *
 * 示例：
 * 番茄采购 100 斤，总金额 300 元。
 */
@Data
public class PurchaseSummaryItem {

    /**
     * 菜品名称。
     *
     * 例如：
     * 番茄、土豆、青椒。
     */
    private String vegetableName;

    /**
     * 采购记录数量。
     *
     * 例如：
     * 今天番茄采购了 3 笔。
     */
    private Integer recordCount;

    /**
     * 采购总数量。
     */
    private BigDecimal totalQuantity;

    /**
     * 采购单位。
     *
     * 例如：
     * 斤、公斤、箱。
     *
     * 注意：
     * 如果同一个菜品存在多个单位，这里 SQL 默认取 MAX(purchase_unit)。
     * 后面如果要更严谨，可以按菜品 + 单位一起分组。
     */
    private String purchaseUnit;

    /**
     * 采购总金额。
     */
    private BigDecimal totalAmount;

    /**
     * 涉及供应商数量。
     */
    private Integer supplierCount;
}