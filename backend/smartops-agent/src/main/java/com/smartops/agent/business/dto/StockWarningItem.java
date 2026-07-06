package com.smartops.agent.business.dto;

import lombok.Data;
import java.math.BigDecimal;

/**
 * 当前库存预警项。
 * 库存预警查询工具的明细项，作为 BusinessQueryResult 的 items 元素返回。
 */
@Data
public class StockWarningItem {
    /** 菜品名称 */
    private String vegetableName;
    /** 当前库存数量 */
    private BigDecimal currentQuantity;
    /** 库存下限（低于该值触发缺货预警） */
    private BigDecimal minQuantity;
    /** 库存上限（高于该值触发积压预警） */
    private BigDecimal maxQuantity;
    /** 建议补货数量 */
    private BigDecimal suggestedReplenishment;
    /** 预警类型（如低于下限/高于上限等预警分类标识） */
    private String warningType;
    /** 预警提示文案 */
    private String warningMessage;
}
