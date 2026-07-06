package com.smartops.agent.business.dto;

import lombok.Data;
import java.math.BigDecimal;

/**
 * 仓库和中转站损耗分析项。
 * 损耗分析查询工具的明细项，作为 BusinessQueryResult 的 items 元素返回。
 */
@Data
public class DamageLossItem {
    /** 菜品名称 */
    private String vegetableName;
    /** 仓库损耗数量 */
    private BigDecimal stockLossQuantity;
    /** 中转站损耗数量 */
    private BigDecimal transferLossQuantity;
    /** 损耗总数量（仓库损耗 + 中转站损耗） */
    private BigDecimal totalLossQuantity;
    /** 同期经营总量（作为损耗率计算的分母） */
    private BigDecimal operationQuantity;
    /** 损耗率（损耗总数量 / 经营总量） */
    private BigDecimal lossRate;
}
