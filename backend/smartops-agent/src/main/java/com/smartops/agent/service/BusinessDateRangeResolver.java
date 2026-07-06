package com.smartops.agent.service;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.*;
import java.time.format.DateTimeParseException;

/**
 * 第二阶段查询工具共用的日期范围解析器。
 */
@Component
public class BusinessDateRangeResolver {
    /** 业务时区固定为东八区，保证“今天/昨天”与门店经营日一致。 */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    /**
     * 将模型提取的日期表达式转换为数据库查询时间范围。
     *
     * @param startDate 开始日期，支持今天、昨天、最近7天和 yyyy-MM-dd
     * @param endDate 结束日期，可为空
     * @param defaultToday 两个日期都为空时是否默认查询今天
     * @return 闭区间的开始和结束时间；允许返回两个 null 表示不限制日期
     * @throws IllegalArgumentException 日期格式错误或结束日期早于开始日期
     */
    public TimeRange resolve(String startDate, String endDate, boolean defaultToday) {
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        // 财务历史查询不应默认截断到今天，因此由调用方明确决定是否使用默认日期。
        if (!StringUtils.hasText(startDate) && !StringUtils.hasText(endDate)) {
            return defaultToday
                    ? new TimeRange(today.atStartOfDay(), today.atTime(LocalTime.MAX))
                    : new TimeRange(null, null);
        }
        if ("今天".equals(startDate)) {
            return new TimeRange(today.atStartOfDay(), today.atTime(LocalTime.MAX));
        }
        if ("昨天".equals(startDate)) {
            LocalDate day = today.minusDays(1);
            return new TimeRange(day.atStartOfDay(), day.atTime(LocalTime.MAX));
        }
        if ("最近7天".equals(startDate) || "近7天".equals(startDate)) {
            return new TimeRange(today.minusDays(6).atStartOfDay(), today.atTime(LocalTime.MAX));
        }
        LocalDate start = parseDate(startDate, "开始日期");
        LocalDate end = StringUtils.hasText(endDate) ? parseDate(endDate, "结束日期") : start;
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("结束日期不能早于开始日期");
        }
        return new TimeRange(start.atStartOfDay(), end.atTime(LocalTime.MAX));
    }

    /**
     * 解析 ISO 日期并转换为对用户友好的参数异常。
     */
    private LocalDate parseDate(String value, String fieldName) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException(fieldName + "格式应为 yyyy-MM-dd");
        }
    }

    /** 查询时间闭区间；两端均为 null 表示不限制日期。 */
    public record TimeRange(LocalDateTime startTime, LocalDateTime endTime) {
    }
}
