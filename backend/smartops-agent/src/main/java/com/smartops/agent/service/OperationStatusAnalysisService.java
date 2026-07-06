package com.smartops.agent.service;

import com.smartops.agent.business.dto.BusinessQueryResult;
import com.smartops.agent.business.dto.DamageLossItem;
import com.smartops.agent.business.dto.OperationStatusReport;
import com.smartops.agent.business.dto.StockWarningItem;
import com.smartops.agent.business.dto.SupplierPayableItem;
import com.smartops.agent.business.dto.TransferStationStockItem;
import com.smartops.agent.purchase.dto.PurchaseSummaryResult;
import com.smartops.agent.security.CurrentUserService;
import com.smartops.agent.security.PermissionCodes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 运营综合分析编排服务。
 *
 * <p>为多工具联合分析工具 analyze_operation_status 提供聚合能力：在一次调用内串行调用
 * 库存预警、损耗、采购、应付款、中转站五个业务查询，组装成一份精简的
 * {@link OperationStatusReport} 交给大模型总结。</p>
 *
 * <p>三条设计约束：
 * <ol>
 *   <li>逐子域权限校验：聚合工具本身只有一个顶层权限码，若不在此逐一校验各子域权限，
 *       会绕过原子查询的权限控制。无权子域降级跳过并记入 skippedSections，避免越权也避免一票否决。</li>
 *   <li>不接收菜品名：全部走全菜品维度（vegetableName 传 null），从根上规避子查询的别名歧义澄清打断聚合。</li>
 *   <li>子域故障隔离：单个子域异常记入 failedSections，其余子域照常，报告整体仍可用。</li>
 * </ol></p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OperationStatusAnalysisService {

    /** 每个子域返回的明细上限，控制交给大模型的 prompt 体积。 */
    private static final int TOP_N = 5;
    /** 两个日期均为空时的默认分析范围关键词。 */
    private static final String DEFAULT_PERIOD = "最近7天";

    /** 经营查询服务：库存预警、损耗、应付款、中转站。 */
    private final BusinessOperationQueryService businessOperationQueryService;
    /** 采购汇总服务。 */
    private final PurchaseSummaryService purchaseSummaryService;
    /** 日期范围解析器：把关键词/日期解析为实际时间区间用于报告回显。 */
    private final BusinessDateRangeResolver dateRangeResolver;
    /** 当前登录用户服务：逐子域权限判断。 */
    private final CurrentUserService currentUserService;

    /**
     * 生成运营综合分析报告。
     *
     * @param startDate 可选开始日期（支持 今天/昨天/最近7天/yyyy-MM-dd），与 endDate 均空时默认最近7天
     * @param endDate   可选结束日期
     * @return 聚合了各子域汇总、要点、跳过与失败说明的运营报告
     */
    public OperationStatusReport analyze(String startDate, String endDate) {
        // 两个日期都没传时默认最近 7 天，给出一个有意义的分析窗口
        String effectiveStart = (!StringUtils.hasText(startDate) && !StringUtils.hasText(endDate))
                ? DEFAULT_PERIOD : startDate;

        OperationStatusReport report = new OperationStatusReport();
        report.setAnalysisPeriod(resolvePeriod(effectiveStart, endDate));

        analyzeStockWarning(report);
        analyzeDamageLoss(report, effectiveStart, endDate);
        analyzePurchase(report, effectiveStart, endDate);
        analyzeSupplierPayable(report, effectiveStart, endDate);
        analyzeTransfer(report, effectiveStart, endDate);

        report.setSuggestion(buildSuggestion(report));
        return report;
    }

    /** 库存预警子域（无日期维度，比对当前库存与阈值）。 */
    private void analyzeStockWarning(OperationStatusReport report) {
        if (!guard(report, "库存预警", PermissionCodes.TOOL_STOCK_QUERY)) {
            return;
        }
        try {
            BusinessQueryResult<StockWarningItem> result =
                    castResult(businessOperationQueryService.queryStockWarning(null, null, Map.of()));
            Map<String, Object> section = new LinkedHashMap<>(result.getSummary());
            // 明细排序：低库存优先、再按建议补货量降序，突出最紧急的补货缺口
            section.put("topItems", topItems(result.getItems(),
                    Comparator.<StockWarningItem, Integer>comparing(
                                    item -> "LOW".equals(item.getWarningType()) ? 0 : 1)
                            .thenComparing(nullSafeDesc(StockWarningItem::getSuggestedReplenishment)),
                    item -> {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("vegetableName", item.getVegetableName());
                        row.put("currentQuantity", item.getCurrentQuantity());
                        row.put("warningType", item.getWarningType());
                        row.put("suggestedReplenishment", item.getSuggestedReplenishment());
                        row.put("warningMessage", item.getWarningMessage());
                        return row;
                    }));
            report.setStockWarningSection(section);

            long lowCount = result.getItems().stream()
                    .filter(item -> "LOW".equals(item.getWarningType())).count();
            if (lowCount > 0) {
                report.getHighlights().add(String.format("有 %d 个菜品触发低库存预警，需优先补货。", lowCount));
            }
        } catch (Exception exception) {
            failSection(report, "库存预警", exception);
        }
    }

    /** 损耗子域。 */
    private void analyzeDamageLoss(OperationStatusReport report, String startDate, String endDate) {
        if (!guard(report, "损耗分析", PermissionCodes.TOOL_LOSS_QUERY)) {
            return;
        }
        try {
            BusinessQueryResult<DamageLossItem> result = castResult(
                    businessOperationQueryService.analyzeDamageLoss(startDate, endDate, null, Map.of()));
            Map<String, Object> section = new LinkedHashMap<>(result.getSummary());
            section.put("topItems", topItems(result.getItems(),
                    nullSafeDesc(DamageLossItem::getTotalLossQuantity),
                    item -> {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("vegetableName", item.getVegetableName());
                        row.put("totalLossQuantity", item.getTotalLossQuantity());
                        row.put("lossRate", item.getLossRate());
                        return row;
                    }));
            report.setDamageLossSection(section);

            result.getItems().stream()
                    .filter(item -> item.getTotalLossQuantity() != null)
                    .max(Comparator.comparing(DamageLossItem::getTotalLossQuantity))
                    .ifPresent(top -> report.getHighlights().add(
                            String.format("损耗量最高的是%s（%s）。", top.getVegetableName(), top.getTotalLossQuantity())));
        } catch (Exception exception) {
            failSection(report, "损耗分析", exception);
        }
    }

    /** 采购子域（仅汇总，不返回明细）。 */
    private void analyzePurchase(OperationStatusReport report, String startDate, String endDate) {
        if (!guard(report, "采购汇总", PermissionCodes.TOOL_PURCHASE_QUERY)) {
            return;
        }
        try {
            Object raw = purchaseSummaryService.querySummary(startDate, endDate, null, null, Map.of());
            if (!(raw instanceof PurchaseSummaryResult result)) {
                throw new IllegalStateException("未预期的采购汇总结果类型: "
                        + (raw == null ? "null" : raw.getClass().getName()));
            }
            Map<String, Object> section = new LinkedHashMap<>();
            section.put("totalRecordCount", result.getTotalRecordCount());
            section.put("totalQuantity", result.getTotalQuantity());
            section.put("totalAmount", result.getTotalAmount());
            report.setPurchaseSection(section);

            if (result.getTotalAmount() != null) {
                report.getHighlights().add(String.format("分析期内采购总额 %s。", result.getTotalAmount()));
            }
        } catch (Exception exception) {
            failSection(report, "采购汇总", exception);
        }
    }

    /** 应付款子域。 */
    private void analyzeSupplierPayable(OperationStatusReport report, String startDate, String endDate) {
        if (!guard(report, "供应商应付款", PermissionCodes.TOOL_FINANCE_UNPAID_QUERY)) {
            return;
        }
        try {
            BusinessQueryResult<SupplierPayableItem> result =
                    businessOperationQueryService.querySupplierPayable(startDate, endDate, null, TOP_N);
            Map<String, Object> section = new LinkedHashMap<>(result.getSummary());
            section.put("topItems", topItems(result.getItems(),
                    nullSafeDesc(SupplierPayableItem::getUnpaidAmount),
                    item -> {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("supplierName", item.getSupplierName());
                        row.put("payableAmount", item.getPayableAmount());
                        row.put("unpaidAmount", item.getUnpaidAmount());
                        return row;
                    }));
            report.setSupplierPayableSection(section);

            result.getItems().stream()
                    .filter(item -> item.getUnpaidAmount() != null
                            && item.getUnpaidAmount().compareTo(BigDecimal.ZERO) > 0)
                    .max(Comparator.comparing(SupplierPayableItem::getUnpaidAmount))
                    .ifPresent(top -> report.getHighlights().add(String.format(
                            "未付款最高的供应商是%s（%s）。", top.getSupplierName(), top.getUnpaidAmount())));
        } catch (Exception exception) {
            failSection(report, "供应商应付款", exception);
        }
    }

    /** 中转站子域。 */
    private void analyzeTransfer(OperationStatusReport report, String startDate, String endDate) {
        if (!guard(report, "中转站库存", PermissionCodes.TOOL_TRANSFER_QUERY)) {
            return;
        }
        try {
            BusinessQueryResult<TransferStationStockItem> result = castResult(
                    businessOperationQueryService.queryTransferStationStock(startDate, endDate, null, Map.of()));
            Map<String, Object> section = new LinkedHashMap<>(result.getSummary());
            section.put("topItems", topItems(result.getItems(),
                    nullSafeDesc(TransferStationStockItem::getUnreceivedAmount),
                    item -> {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("vegetableName", item.getVegetableName());
                        row.put("currentQuantity", item.getCurrentQuantity());
                        row.put("unreceivedAmount", item.getUnreceivedAmount());
                        return row;
                    }));
            report.setTransferSection(section);
        } catch (Exception exception) {
            failSection(report, "中转站库存", exception);
        }
    }

    /**
     * 子域权限门槛：无权限时记入 skippedSections 并返回 false（跳过该子域）。
     *
     * @return true 表示有权限、可继续查询
     */
    private boolean guard(OperationStatusReport report, String label, String permissionCode) {
        if (currentUserService.hasPermission(permissionCode)) {
            return true;
        }
        report.getSkippedSections().add(label + "（缺少权限 " + permissionCode + "）");
        return false;
    }

    /** 记录子域查询失败：只对外暴露安全文案，详细堆栈进日志。 */
    private void failSection(OperationStatusReport report, String label, Exception exception) {
        log.warn("运营综合分析子域查询失败：{}", label, exception);
        report.getFailedSections().add(label + "查询失败");
    }

    /** 解析分析时间范围用于报告回显（起止日期 + 实际生效时间点）。 */
    private Map<String, Object> resolvePeriod(String startDate, String endDate) {
        Map<String, Object> period = new LinkedHashMap<>();
        period.put("startDate", startDate);
        period.put("endDate", endDate);
        try {
            BusinessDateRangeResolver.TimeRange range = dateRangeResolver.resolve(startDate, endDate, true);
            period.put("resolvedStartTime", range.startTime());
            period.put("resolvedEndTime", range.endTime());
        } catch (RuntimeException exception) {
            // 日期表达式非法不应中断整份报告，仅在范围里标注
            period.put("resolveError", "日期范围无法解析，各子域按各自默认范围查询");
        }
        return period;
    }

    /** 按给定排序取前 TOP_N 条，并用 mapper 转换为精简的明细 Map。 */
    private <T> List<Map<String, Object>> topItems(List<T> items, Comparator<T> comparator,
                                                   Function<T, Map<String, Object>> mapper) {
        return items.stream()
                .sorted(comparator)
                .limit(TOP_N)
                .map(mapper)
                .toList();
    }

    /** 生成一个按 BigDecimal 字段降序、null 值排最后的比较器。 */
    private <T> Comparator<T> nullSafeDesc(Function<T, BigDecimal> getter) {
        return Comparator.comparing(getter,
                Comparator.nullsLast(Comparator.reverseOrder()));
    }

    /** 组装给大模型的总结指引，反映当前报告的完整度。 */
    private String buildSuggestion(OperationStatusReport report) {
        StringBuilder builder = new StringBuilder(
                "请综合各子域汇总与要点，给出一段运营状况总结，先说结论再列关键数据。");
        if (!report.getSkippedSections().isEmpty()) {
            builder.append("以下子域因权限不足未纳入分析：")
                    .append(String.join("、", report.getSkippedSections())).append("。");
        }
        if (!report.getFailedSections().isEmpty()) {
            builder.append("以下子域查询失败，请在总结中说明数据缺失：")
                    .append(String.join("、", report.getFailedSections())).append("。");
        }
        return builder.toString();
    }

    /**
     * 把子域返回的 Object 转为 BusinessQueryResult。
     *
     * <p>因聚合场景 vegetableName 恒为 null，子服务不会走澄清分支，返回必为
     * BusinessQueryResult；若类型意外则抛异常，由子域 try-catch 记入 failedSections。</p>
     */
    @SuppressWarnings("unchecked")
    private <T> BusinessQueryResult<T> castResult(Object raw) {
        if (raw instanceof BusinessQueryResult<?> result) {
            return (BusinessQueryResult<T>) result;
        }
        throw new IllegalStateException("未预期的查询结果类型: "
                + (raw == null ? "null" : raw.getClass().getName()));
    }
}
