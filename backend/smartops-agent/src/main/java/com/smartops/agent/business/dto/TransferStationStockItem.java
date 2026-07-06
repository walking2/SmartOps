package com.smartops.agent.business.dto;

import lombok.Data;
import java.math.BigDecimal;

/**
 * 中转站库存及收款汇总项。
 * 中转站库存查询工具的明细项，作为 BusinessQueryResult 的 items 元素返回。
 */
@Data
public class TransferStationStockItem {
    /** 菜品名称 */
    private String vegetableName;
    /** 入站数量 */
    private BigDecimal inboundQuantity;
    /** 出站数量 */
    private BigDecimal outboundQuantity;
    /** 退货数量 */
    private BigDecimal returnQuantity;
    /** 损耗数量 */
    private BigDecimal damagedQuantity;
    /** 当前在站库存数量 */
    private BigDecimal currentQuantity;
    /** 应收总金额 */
    private BigDecimal receivableAmount;
    /** 已收金额 */
    private BigDecimal receivedAmount;
    /** 未收金额（应收 - 已收） */
    private BigDecimal unreceivedAmount;
}
