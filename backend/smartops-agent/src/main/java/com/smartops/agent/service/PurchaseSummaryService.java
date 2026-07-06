package com.smartops.agent.service;


import com.smartops.agent.dto.StockQueryResultDTO;
import com.smartops.agent.dto.VegetableNormalizeResultDTO;
import com.smartops.agent.mapper.PurchaseSummaryMapper;
import com.smartops.agent.context.PendingToolCallContext;
import com.smartops.agent.purchase.dto.PurchaseSummaryItem;
import com.smartops.agent.purchase.dto.PurchaseSummaryResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.UUID;

/**
 * 采购汇总业务服务。
 *
 * 作用：
 * 1. 接收工具层传来的查询条件。
 * 2. 解析时间范围。
 * 3. 调用 Mapper 查询采购汇总。
 * 4. 计算总采购笔数、总数量、总金额。
 */
@Service
@RequiredArgsConstructor
public class PurchaseSummaryService {

    /**
     * 业务时区。
     *
     * 你的 MySQL 配置里使用的是 Asia/Shanghai，
     * 所以这里也使用 Asia/Shanghai，避免“今天、昨天”计算不一致。
     */
    private static final ZoneId BUSINESS_ZONE_ID = ZoneId.of("Asia/Shanghai");

    /**
     * 采购汇总 Mapper。
     */
    private final PurchaseSummaryMapper purchaseSummaryMapper;

    /** 菜品别名服务：查询前先做名称标准化。 */
    private final VegetableAliasService vegetableAliasService;
    /** 澄清上下文服务：菜品名多义时保存待确认的工具调用。 */
    private final AgentClarificationService agentClarificationService;

    /**
     * 查询采购汇总。
     *
     * @param startDate 开始日期，可以为空，例如：2026-07-02、今天、昨天、最近7天
     * @param endDate 结束日期，可以为空，例如：2026-07-02
     * @param vegetableName 菜品名称，可以为空
     * @param conversationId 会话 ID，菜品名多义时用于保存澄清上下文
     * @param arguments 原始工具参数，澄清确认后据此恢复本次调用
     * @return 采购汇总结果；菜品名多义或匹配失败时返回带提示的 StockQueryResultDTO
     */
    public Object querySummary(String startDate, String endDate, String vegetableName,
                               String conversationId, Map<String, Object> arguments) {


        // 传了菜品名时先做标准化，多义或匹配失败都不能继续查询
        if(StringUtils.hasText(vegetableName)){
            StockQueryResultDTO result = vegetableAliasService.getStandardName(vegetableName);
            if (result.isNeedConfirm()) {
                // 多义分支：保存澄清上下文，等用户从候选项中确认后重放本工具
                String resolvedConversationId = StringUtils.hasText(conversationId)
                        ? conversationId : UUID.randomUUID().toString();
                PendingToolCallContext context = new PendingToolCallContext();
                context.setConversationId(resolvedConversationId);
                context.setToolName("query_purchase_summary");
                context.setFieldName("vegetableName");
                context.setArguments(arguments == null ? Map.of() : Map.copyOf(arguments));
                context.setCandidates(result.getCandidates());
                context.setCreatedTime(LocalDateTime.now());
                agentClarificationService.savePendingContext(context);
                result.setConversationId(resolvedConversationId);
                return result;
            }
            // message 有值表示匹配失败（如未找到别名），直接返回提示
            if(StringUtils.hasText(result.getMessage())){
                return  result;
            }
            // 唯一命中：后续查询使用标准菜品名
            vegetableName = result.getStandardName();
        }

        TimeRange timeRange = resolveTimeRange(startDate, endDate);

        String safeVegetableName = normalizeBlankToNull(vegetableName);

        List<PurchaseSummaryItem> items = purchaseSummaryMapper.queryPurchaseSummary(
                timeRange.startTime(),
                timeRange.endTime(),
                safeVegetableName
        );

        PurchaseSummaryResult purchaseSummaryResult = new PurchaseSummaryResult();
        purchaseSummaryResult.setStartTime(timeRange.startTime());
        purchaseSummaryResult.setEndTime(timeRange.endTime());
        purchaseSummaryResult.setVegetableName(safeVegetableName);
        purchaseSummaryResult.setItems(items);
        purchaseSummaryResult.setTotalRecordCount(calculateTotalRecordCount(items));
        purchaseSummaryResult.setTotalQuantity(calculateTotalQuantity(items));
        purchaseSummaryResult.setTotalAmount(calculateTotalAmount(items));

        return purchaseSummaryResult;
    }

    /**
     * 解析查询时间范围。
     *
     * 默认规则：
     * 1. 如果 startDate 和 endDate 都为空，默认查询今天。
     * 2. 如果 startDate 是“今天”，查询今天。
     * 3. 如果 startDate 是“昨天”，查询昨天。
     * 4. 如果 startDate 是“最近7天”或“近7天”，查询最近 7 天。
     * 5. 如果传入 yyyy-MM-dd，则自动转成当天 00:00:00 到 23:59:59。
     *
     * @param startDate 开始日期表达式
     * @param endDate 结束日期表达式
     * @return 时间范围
     */
    private TimeRange resolveTimeRange(String startDate, String endDate) {
        String safeStartDate = normalizeBlankToNull(startDate);
        String safeEndDate = normalizeBlankToNull(endDate);

        LocalDate today = LocalDate.now(BUSINESS_ZONE_ID);

        if (safeStartDate == null && safeEndDate == null) {
            return new TimeRange(today.atStartOfDay(), today.atTime(LocalTime.MAX));
        }

        if ("今天".equals(safeStartDate)) {
            return new TimeRange(today.atStartOfDay(), today.atTime(LocalTime.MAX));
        }

        if ("昨天".equals(safeStartDate)) {
            LocalDate yesterday = today.minusDays(1);
            return new TimeRange(yesterday.atStartOfDay(), yesterday.atTime(LocalTime.MAX));
        }

        if ("最近7天".equals(safeStartDate) || "近7天".equals(safeStartDate)) {
            LocalDate start = today.minusDays(6);
            return new TimeRange(start.atStartOfDay(), today.atTime(LocalTime.MAX));
        }

        LocalDateTime startTime = parseStartTime(safeStartDate, today);
        LocalDateTime endTime = parseEndTime(safeEndDate, startTime.toLocalDate());

        return new TimeRange(startTime, endTime);
    }

    /**
     * 解析开始时间。
     *
     * @param value 开始时间字符串
     * @param defaultDate 默认日期
     * @return 开始时间
     */
    private LocalDateTime parseStartTime(String value, LocalDate defaultDate) {
        if (value == null) {
            return defaultDate.atStartOfDay();
        }

        LocalDate date = tryParseDate(value);

        if (date != null) {
            return date.atStartOfDay();
        }

        LocalDateTime dateTime = tryParseDateTime(value);

        if (dateTime != null) {
            return dateTime;
        }

        throw new IllegalArgumentException("无法解析开始日期：" + value);
    }

    /**
     * 解析结束时间。
     *
     * @param value 结束时间字符串
     * @param defaultDate 默认日期
     * @return 结束时间
     */
    private LocalDateTime parseEndTime(String value, LocalDate defaultDate) {
        if (value == null) {
            return defaultDate.atTime(LocalTime.MAX);
        }

        if ("今天".equals(value)) {
            LocalDate today = LocalDate.now(BUSINESS_ZONE_ID);
            return today.atTime(LocalTime.MAX);
        }

        if ("昨天".equals(value)) {
            LocalDate yesterday = LocalDate.now(BUSINESS_ZONE_ID).minusDays(1);
            return yesterday.atTime(LocalTime.MAX);
        }

        LocalDate date = tryParseDate(value);

        if (date != null) {
            return date.atTime(LocalTime.MAX);
        }

        LocalDateTime dateTime = tryParseDateTime(value);

        if (dateTime != null) {
            return dateTime;
        }

        throw new IllegalArgumentException("无法解析结束日期：" + value);
    }

    /**
     * 尝试解析 yyyy-MM-dd 格式日期。
     *
     * @param value 日期字符串
     * @return LocalDate，解析失败返回 null
     */
    private LocalDate tryParseDate(String value) {
        try {
            return LocalDate.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd"));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 尝试解析常见日期时间格式。
     *
     * 支持：
     * 1. yyyy-MM-dd HH:mm:ss
     * 2. yyyy-MM-dd HH:mm
     * 3. yyyy-MM-dd'T'HH:mm:ss
     * 4. yyyy-MM-dd'T'HH:mm
     *
     * @param value 日期时间字符串
     * @return LocalDateTime，解析失败返回 null
     */
    private LocalDateTime tryParseDateTime(String value) {
        DateTimeFormatter[] formatters = new DateTimeFormatter[]{
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
                DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"),
                DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
        };

        for (DateTimeFormatter formatter : formatters) {
            try {
                return LocalDateTime.parse(value, formatter);
            } catch (Exception ignored) {
                // 当前格式解析失败，继续尝试下一个格式。
            }
        }

        return null;
    }

    /**
     * 计算总采购记录数。
     *
     * @param items 汇总明细
     * @return 总记录数
     */
    private Integer calculateTotalRecordCount(List<PurchaseSummaryItem> items) {
        if (items == null || items.isEmpty()) {
            return 0;
        }

        return items.stream()
                .map(PurchaseSummaryItem::getRecordCount)
                .filter(Objects::nonNull)
                .reduce(0, Integer::sum);
    }

    /**
     * 计算总采购数量。
     *
     * @param items 汇总明细
     * @return 总采购数量
     */
    private BigDecimal calculateTotalQuantity(List<PurchaseSummaryItem> items) {
        if (items == null || items.isEmpty()) {
            return BigDecimal.ZERO;
        }

        return items.stream()
                .map(PurchaseSummaryItem::getTotalQuantity)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * 计算总采购金额。
     *
     * @param items 汇总明细
     * @return 总采购金额
     */
    private BigDecimal calculateTotalAmount(List<PurchaseSummaryItem> items) {
        if (items == null || items.isEmpty()) {
            return BigDecimal.ZERO;
        }

        return items.stream()
                .map(PurchaseSummaryItem::getTotalAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * 空字符串转 null。
     *
     * @param value 原字符串
     * @return 处理后的字符串
     */
    private String normalizeBlankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }

    /**
     * 内部时间范围对象。
     *
     * @param startTime 开始时间
     * @param endTime 结束时间
     */
    private record TimeRange(LocalDateTime startTime, LocalDateTime endTime) {
    }
}
