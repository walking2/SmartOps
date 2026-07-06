package com.smartops.agent.service;

import com.smartops.agent.business.dto.*;
import com.smartops.agent.mapper.BusinessOperationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.*;

/**
 * 第二阶段四个经营查询工具的业务汇总服务。
 */
@Service
@RequiredArgsConstructor
public class BusinessOperationQueryService {
    /** 经营查询 Mapper：供应商账款、中转站、损耗、库存预警等聚合 SQL。 */
    private final BusinessOperationMapper mapper;
    /** 日期范围解析器：把“今天/昨天/最近7天”等表达式转成查询时间区间。 */
    private final BusinessDateRangeResolver dateRangeResolver;
    /** 菜品标准化组件：别名转标准名，多义时触发澄清暂停。 */
    private final BusinessVegetableResolver vegetableResolver;

    /**
     * 查询供应商账款汇总。
     *
     * <p>未指定日期时按全部历史采购统计；金额直接汇总采购表中的应付、已付和未付字段，
     * 不根据采购总额二次推导，避免财务口径发生偏差。</p>
     *
     * @param startDate 可选开始日期
     * @param endDate 可选结束日期
     * @param supplierName 可选供应商完整名称
     * @param limit 返回供应商数量，限制在 1～100
     * @return 供应商账款查询条件、汇总金额、明细和处理建议
     */
    public BusinessQueryResult<SupplierPayableItem> querySupplierPayable(
            String startDate, String endDate, String supplierName, Integer limit) {
        BusinessDateRangeResolver.TimeRange range =
                dateRangeResolver.resolve(startDate, endDate, false);
        // 排行数量设置上限，避免模型传入异常大值导致一次查询返回过多财务数据。
        int safeLimit = limit == null ? 20 : Math.min(Math.max(limit, 1), 100);
        String supplier = trimToNull(supplierName);
        List<SupplierPayableItem> items = safeList(mapper.querySupplierPayable(
                range.startTime(), range.endTime(), supplier, safeLimit));

        BusinessQueryResult<SupplierPayableItem> result = new BusinessQueryResult<>();
        addDateCondition(result, startDate, endDate, range);
        result.getQueryCondition().put("supplierName", supplier);
        result.getQueryCondition().put("limit", safeLimit);
        result.setItems(items);
        result.getSummary().put("supplierCount", items.size());
        result.getSummary().put("payableAmount", sum(items, SupplierPayableItem::getPayableAmount));
        result.getSummary().put("paidAmount", sum(items, SupplierPayableItem::getPaidAmount));
        result.getSummary().put("unpaidAmount", sum(items, SupplierPayableItem::getUnpaidAmount));
        result.setSuggestion(items.stream().anyMatch(item -> positive(item.getUnpaidAmount()))
                ? "建议优先处理未付款金额较高的供应商。"
                : "当前查询范围内没有供应商欠款。");
        return result;
    }

    /**
     * 查询中转站在指定时间范围内的库存流转和收款情况。
     *
     * @param startDate 可选开始日期，未传时默认今天
     * @param endDate 可选结束日期
     * @param vegetableName 可选菜品名称或别名
     * @param arguments 原始工具参数，用于发生别名歧义时恢复工具调用
     * @return 正常业务结果，或需要用户澄清的菜品候选结果
     */
    public Object queryTransferStationStock(String startDate, String endDate, String vegetableName,
                                            Map<String, Object> arguments) {
        BusinessVegetableResolver.Resolution resolution =
                vegetableResolver.resolve(vegetableName, "query_transfer_station_stock", arguments);
        // 菜品存在多候选时必须立即暂停，不能带着不确定参数继续查询。
        if (resolution.terminalResult() != null) return resolution.terminalResult();
        BusinessDateRangeResolver.TimeRange range =
                dateRangeResolver.resolve(startDate, endDate, true);
        List<TransferStationStockItem> items = safeList(mapper.queryTransferStationStock(
                range.startTime(), range.endTime(), resolution.standardName()));

        BusinessQueryResult<TransferStationStockItem> result = new BusinessQueryResult<>();
        addDateCondition(result, startDate, endDate, range);
        result.getQueryCondition().put("vegetableName", resolution.standardName());
        result.setItems(items);
        result.getSummary().put("vegetableCount", items.size());
        result.getSummary().put("currentQuantity", sum(items, TransferStationStockItem::getCurrentQuantity));
        result.getSummary().put("receivableAmount", sum(items, TransferStationStockItem::getReceivableAmount));
        result.getSummary().put("unreceivedAmount", sum(items, TransferStationStockItem::getUnreceivedAmount));
        result.setSuggestion(items.stream().anyMatch(item -> positive(item.getUnreceivedAmount()))
                ? "存在未收款，请结合销售点账期及时跟进。"
                : "当前查询范围内未发现中转站未收款。");
        return result;
    }

    /**
     * 合并分析仓库和中转站损耗。
     *
     * <p>Mapper 先按数据来源分别聚合，再在最外层按菜品合并，
     * 防止不同业务表之间直接关联导致记录数量相乘。</p>
     *
     * @param startDate 可选开始日期，未传时默认今天
     * @param endDate 可选结束日期
     * @param vegetableName 可选菜品名称或别名
     * @param arguments 原始工具参数
     * @return 损耗汇总或菜品澄清结果
     */
    public Object analyzeDamageLoss(String startDate, String endDate, String vegetableName,
                                    Map<String, Object> arguments) {
        BusinessVegetableResolver.Resolution resolution =
                vegetableResolver.resolve(vegetableName, "analyze_damage_loss", arguments);
        if (resolution.terminalResult() != null) return resolution.terminalResult();
        BusinessDateRangeResolver.TimeRange range =
                dateRangeResolver.resolve(startDate, endDate, true);
        List<DamageLossItem> items = safeList(mapper.analyzeDamageLoss(
                range.startTime(), range.endTime(), resolution.standardName()));

        BusinessQueryResult<DamageLossItem> result = new BusinessQueryResult<>();
        addDateCondition(result, startDate, endDate, range);
        result.getQueryCondition().put("vegetableName", resolution.standardName());
        result.setItems(items);
        result.getSummary().put("vegetableCount", items.size());
        result.getSummary().put("totalLossQuantity", sum(items, DamageLossItem::getTotalLossQuantity));
        result.getSummary().put("maxLossRate", items.stream().map(DamageLossItem::getLossRate)
                .filter(Objects::nonNull).max(BigDecimal::compareTo).orElse(BigDecimal.ZERO));
        result.setSuggestion(items.isEmpty()
                ? "当前查询范围内没有损耗记录。"
                : "建议重点复盘损耗量和损耗率排名靠前的菜品。");
        return result;
    }

    /**
     * 根据库存规则查询低库存和高库存预警。
     *
     * @param vegetableName 可选菜品名称或别名
     * @param warningType 可选预警类型：LOW/HIGH
     * @param arguments 原始工具参数
     * @return 库存预警结果或菜品澄清结果
     */
    public Object queryStockWarning(String vegetableName, String warningType,
                                    Map<String, Object> arguments) {
        BusinessVegetableResolver.Resolution resolution =
                vegetableResolver.resolve(vegetableName, "query_stock_warning", arguments);
        if (resolution.terminalResult() != null) return resolution.terminalResult();
        String safeType = normalizeWarningType(warningType);
        List<StockWarningItem> items = safeList(
                mapper.queryStockWarning(resolution.standardName(), safeType));

        BusinessQueryResult<StockWarningItem> result = new BusinessQueryResult<>();
        result.getQueryCondition().put("vegetableName", resolution.standardName());
        result.getQueryCondition().put("warningType", safeType);
        result.setItems(items);
        result.getSummary().put("warningCount", items.size());
        result.getSummary().put("lowStockCount",
                items.stream().filter(item -> "LOW".equals(item.getWarningType())).count());
        result.getSummary().put("highStockCount",
                items.stream().filter(item -> "HIGH".equals(item.getWarningType())).count());
        result.getSummary().put("suggestedReplenishment",
                sum(items, StockWarningItem::getSuggestedReplenishment));
        result.setSuggestion(items.isEmpty()
                ? "当前没有触发库存预警。"
                : "请优先处理低库存补货，并关注高库存周转。");
        return result;
    }

    /**
     * 记录用户输入日期和实际生效范围。
     * 默认日期属于隐式条件，因此必须把解析后的时间一并返回，便于审计。
     */
    private void addDateCondition(BusinessQueryResult<?> result, String startDate, String endDate,
                                  BusinessDateRangeResolver.TimeRange range) {
        result.getQueryCondition().put("startDate", trimToNull(startDate));
        result.getQueryCondition().put("endDate", trimToNull(endDate));
        // 同时返回实际生效时间，明确“默认今天”等隐式条件。
        result.getQueryCondition().put("resolvedStartTime", range.startTime());
        result.getQueryCondition().put("resolvedEndTime", range.endTime());
    }

    /**
     * 将中英文预警类型统一为数据库查询使用的 LOW/HIGH。
     */
    private String normalizeWarningType(String value) {
        if (!StringUtils.hasText(value)) return null;
        String type = value.trim().toUpperCase(Locale.ROOT);
        if (Set.of("LOW", "不足", "低库存").contains(type)) return "LOW";
        if (Set.of("HIGH", "过高", "高库存").contains(type)) return "HIGH";
        throw new IllegalArgumentException("warningType 仅支持 LOW 或 HIGH");
    }

    /** 将空白字符串标准化为 null，简化 MyBatis 动态条件。 */
    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /** 判断金额或数量是否为正数。 */
    private boolean positive(BigDecimal value) {
        return value != null && value.compareTo(BigDecimal.ZERO) > 0;
    }

    /** Mapper 返回 null 时统一转换为空列表，避免上层出现空指针。 */
    private <T> List<T> safeList(List<T> items) {
        return items == null ? List.of() : items;
    }

    /** 使用 BigDecimal 汇总金额和数量，避免浮点精度问题。 */
    private <T> BigDecimal sum(List<T> items, java.util.function.Function<T, BigDecimal> getter) {
        return items.stream().map(getter).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
