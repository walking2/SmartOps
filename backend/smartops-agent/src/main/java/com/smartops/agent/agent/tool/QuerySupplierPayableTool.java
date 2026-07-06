package com.smartops.agent.agent.tool;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.security.PermissionCodes;
import com.smartops.agent.service.BusinessOperationQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/** 查询供应商应付款、已付款、未付款和欠款排行。 */
@Component
@RequiredArgsConstructor
public class QuerySupplierPayableTool extends AbstractBusinessQueryTool {
    /** 业务运营查询服务，承接供应商账款的实际查询逻辑。 */
    private final BusinessOperationQueryService service;

    /** @return 供应商账款查询工具名 */
    @Override
    public String getToolName() {
        return "query_supplier_payable";
    }

    /**
     * 声明供应商账款、欠款排行等适用场景。
     * 未指定日期表示全部历史账款，这是与其他“默认今天”工具的重要区别。
     * 暴露给 DeepSeek 的参数契约：startDate、endDate、supplierName 为可选 string，limit 为可选 number。
     *
     * @return 供应商账款查询工具定义
     */
    @Override
    public AgentToolDefinition getDefinition() {
        return definition(
                "查询供应商应付款、已付款、未付款、欠款金额或供应商欠款排行。未指定日期时查询全部历史采购账款。",
                PermissionCodes.TOOL_FINANCE_UNPAID_QUERY,
                param("startDate", "可选，开始日期：今天、昨天、最近7天或 yyyy-MM-dd", false),
                param("endDate", "可选，结束日期 yyyy-MM-dd", false),
                param("supplierName", "可选，供应商完整名称；不传则返回供应商排行", false),
                param("limit", "number", "可选，排行数量，默认20，最大100", false));
    }

    /**
     * @param params 日期、供应商和排行数量
     * @return 供应商财务汇总
     */
    @Override
    public Object execute(Map<String, Object> params) {
        return service.querySupplierPayable(text(params, "startDate"), text(params, "endDate"),
                text(params, "supplierName"), integer(params, "limit"));
    }
}
