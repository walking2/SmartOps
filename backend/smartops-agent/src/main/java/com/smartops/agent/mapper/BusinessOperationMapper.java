package com.smartops.agent.mapper;

import com.smartops.agent.business.dto.*;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/** 第二阶段经营查询 Mapper。 */
@Mapper
public interface BusinessOperationMapper {
    /**
     * 按供应商汇总采购表中的应付、已付和未付金额。
     */
    List<SupplierPayableItem> querySupplierPayable(
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("supplierName") String supplierName,
            @Param("limit") Integer limit);

    /**
     * 按菜品汇总中转站入库、出库、退货、损耗和收款数据。
     */
    List<TransferStationStockItem> queryTransferStationStock(
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("vegetableName") String vegetableName);

    /**
     * 分别聚合仓库和中转站损耗后再按菜品合并。
     */
    List<DamageLossItem> analyzeDamageLoss(
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("vegetableName") String vegetableName);

    /**
     * 使用 stock_warning_rule 中的阈值查询当前库存预警。
     */
    List<StockWarningItem> queryStockWarning(
            @Param("vegetableName") String vegetableName,
            @Param("warningType") String warningType);
}
