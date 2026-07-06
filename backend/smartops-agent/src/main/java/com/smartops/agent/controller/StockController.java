package com.smartops.agent.controller;

import com.smartops.agent.common.ApiResponse;
import com.smartops.agent.dto.CurrentStockDTO;
import com.smartops.agent.dto.StockQueryResultDTO;
import com.smartops.agent.security.PermissionCodes;
import com.smartops.agent.service.StockService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * 库存查询接口。
 *
 * 面向前端页面的库存数据查询入口，同类能力也以 Agent 工具形式暴露给大模型调用。
 */
@RestController
@RequestMapping("/api/stock")
public class StockController {

    /** 库存业务服务。 */
    private final StockService stockService;

    public StockController(StockService stockService) {
        this.stockService = stockService;
    }

    /**
     * 查询当前全部库存列表。
     *
     * 权限要求：需要库存查询权限（@PreAuthorize HAS_STOCK_QUERY）。
     *
     * @return 当前库存明细列表
     */
    @GetMapping("/current")
    @PreAuthorize(PermissionCodes.HAS_STOCK_QUERY)
    public ApiResponse<List<CurrentStockDTO>> queryCurrentStock() {
        List<CurrentStockDTO> list = stockService.queryCurrentStock();
        return ApiResponse.success(list);
    }
  /*  @GetMapping("/current/detail")
    public ApiResponse<StockQueryResultDTO > queryCurrentStockByVegetableName(@RequestParam String vegetableName) {
        StockQueryResultDTO result = stockService.queryCurrentStockWithNormalize(vegetableName,vegetableName,p);
        return ApiResponse.success(result);
    }*/
}