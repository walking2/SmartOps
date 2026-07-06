package com.smartops.agent.agent.tool;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.security.PermissionCodes;
import com.smartops.agent.service.BusinessOperationQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/** 查询中转站库存流转、销售金额和未收款。 */
@Component
@RequiredArgsConstructor
public class QueryTransferStationStockTool extends AbstractBusinessQueryTool {
    /** 业务运营查询服务，承接中转站库存流转的实际查询逻辑。 */
    private final BusinessOperationQueryService service;

    /** @return 中转站库存查询工具名 */
    @Override
    public String getToolName() {
        return "query_transfer_station_stock";
    }

    /**
     * 声明中转站库存流转及应收账款查询参数。
     * 暴露给 DeepSeek 的参数契约：startDate、endDate、vegetableName 均为可选 string。
     *
     * @return 中转站库存查询工具定义
     */
    @Override
    public AgentToolDefinition getDefinition() {
        return definition(
                "查询中转站菜品入库、出库、退货、损耗、当前数量、应收金额、已收金额和未收款。默认查询今天。",
                PermissionCodes.TOOL_TRANSFER_QUERY,
                param("startDate", "可选，开始日期：今天、昨天、最近7天或 yyyy-MM-dd", false),
                param("endDate", "可选，结束日期 yyyy-MM-dd", false),
                param("vegetableName", "可选，菜品标准名或别名", false));
    }

    /**
     * @param params 日期、菜品及内部会话参数
     * @return 中转站汇总或菜品澄清结果
     */
    @Override
    public Object execute(Map<String, Object> params) {
        return service.queryTransferStationStock(text(params, "startDate"), text(params, "endDate"),
                text(params, "vegetableName"), params);
    }
}
