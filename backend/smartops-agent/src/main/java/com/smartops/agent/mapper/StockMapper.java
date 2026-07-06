package com.smartops.agent.mapper;

import com.smartops.agent.dto.CurrentStockDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;


import java.util.List;

/**
 * 库存查询 Mapper，SQL 定义在 resources/mapper/StockMapper.xml 中。
 * 基于 stock_table 的出入库流水（入库/出库/损耗/退货）聚合计算当前库存。
 */
@Mapper
public interface StockMapper {


    /** 查询全部菜品的当前库存汇总，按当前库存量降序排列。 */
    List<CurrentStockDTO> queryCurrentStock();


    /** 按菜品标准名称查询单个菜品的当前库存汇总，无记录时返回 null。 */
    CurrentStockDTO queryCurrentStockByVegetableName(@Param("vegetableName") String vegetableName);
}