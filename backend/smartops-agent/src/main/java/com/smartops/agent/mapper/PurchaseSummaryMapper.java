package com.smartops.agent.mapper;

import com.smartops.agent.purchase.dto.PurchaseSummaryItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 采购汇总 Mapper。
 *
 * 作用：
 * 1. 查询采购表中的采购汇总数据。
 * 2. 支持按时间范围查询。
 * 3. 支持按菜品名称查询。
 *
 * 注意：
 * SQL 写在 resources/mapper/PurchaseSummaryMapper.xml 中。
 */
@Mapper
public interface PurchaseSummaryMapper {

    /**
     * 查询采购汇总。
     *
     * @param startTime 查询开始时间
     * @param endTime 查询结束时间
     * @param vegetableName 菜品名称，可以为空
     * @return 采购汇总明细列表
     */
    List<PurchaseSummaryItem> queryPurchaseSummary(
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("vegetableName") String vegetableName
    );
}