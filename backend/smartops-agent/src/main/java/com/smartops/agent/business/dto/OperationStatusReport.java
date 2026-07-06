package com.smartops.agent.business.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 运营综合分析报告。
 *
 * <p>多工具联合分析工具 analyze_operation_status 的返回结构，聚合库存预警、损耗、
 * 采购、应付款、中转站五个子域的查询结果。为控制交给大模型总结的 prompt 体积，
 * 每个子域只保留汇总（summary）与至多 5 条明细，不返回全量列表。</p>
 *
 * <p>无权限的子域记入 {@link #skippedSections}、查询失败的子域记入
 * {@link #failedSections}，保证部分子域不可用时报告仍然可用。</p>
 */
@Data
public class OperationStatusReport {
    /** 实际生效的分析时间范围（起止日期与解析后的时间点）。 */
    private Map<String, Object> analysisPeriod = new LinkedHashMap<>();

    /** 库存预警子域：低/高库存数量汇总 + 补货缺口 top 5。无该子域时为 null。 */
    private Map<String, Object> stockWarningSection;
    /** 损耗子域：损耗量与最高损耗率汇总 + 损耗量 top 5。无该子域时为 null。 */
    private Map<String, Object> damageLossSection;
    /** 采购子域：总笔数/总量/总金额（不含明细）。无该子域时为 null。 */
    private Map<String, Object> purchaseSection;
    /** 应付款子域：应付/已付/未付汇总 + 欠款 top 5 供应商。无该子域时为 null。 */
    private Map<String, Object> supplierPayableSection;
    /** 中转站子域：在站库存与收款汇总 + 未收款 top 5。无该子域时为 null。 */
    private Map<String, Object> transferSection;

    /** Java 侧预计算的分析要点，供大模型直接引用（如“3 个菜品触发低库存预警”）。 */
    private List<String> highlights = new ArrayList<>();
    /** 因当前用户缺少对应子权限而跳过的子域说明。 */
    private List<String> skippedSections = new ArrayList<>();
    /** 查询过程中发生异常、未能纳入报告的子域说明（仅安全文案）。 */
    private List<String> failedSections = new ArrayList<>();
    /** 给大模型的总结指引。 */
    private String suggestion;
}
