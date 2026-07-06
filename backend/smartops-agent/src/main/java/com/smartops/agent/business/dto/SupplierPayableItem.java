package com.smartops.agent.business.dto;

import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 供应商应付款汇总项。
 * 供应商应付款查询工具的明细项，作为 BusinessQueryResult 的 items 元素返回。
 */
@Data
public class SupplierPayableItem {
    /** 供应商名称 */
    private String supplierName;
    /** 采购单笔数 */
    private Integer purchaseCount;
    /** 应付总金额 */
    private BigDecimal payableAmount;
    /** 已付金额 */
    private BigDecimal paidAmount;
    /** 未付金额（应付 - 已付） */
    private BigDecimal unpaidAmount;
    /** 最近一次采购时间 */
    private LocalDateTime lastPurchaseTime;
}
