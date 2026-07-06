package com.smartops.agent.agent.tool;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.security.PermissionCodes;
import com.smartops.agent.service.BusinessOperationQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/** 查询库存不足、库存过高和补货建议。 */
@Component
@RequiredArgsConstructor
public class QueryStockWarningTool extends AbstractBusinessQueryTool {
    /** 业务运营查询服务，承接库存预警的实际查询逻辑。 */
    private final BusinessOperationQueryService service;

    /** @return 库存预警工具名 */
    @Override
    public String getToolName() {
        return "query_stock_warning";
    }

    /**
     * 声明低库存、高库存和补货建议查询场景。
     * 暴露给 DeepSeek 的参数契约：vegetableName、warningType 均为可选 string。
     *
     * @return 库存预警工具定义
     */
    @Override
    public AgentToolDefinition getDefinition() {
        return definition(
                "根据库存预警规则查询库存不足、需要补货、库存过高或周转异常的菜品，并给出建议补货数量。",
                PermissionCodes.TOOL_STOCK_QUERY,
                param("vegetableName", "可选，菜品标准名或别名", false),
                param("warningType", "可选，LOW 表示库存不足，HIGH 表示库存过高", false));
    }

    /**
     * @param params 菜品、预警类型及内部会话参数
     * @return 库存预警或菜品澄清结果
     */
    @Override
    public Object execute(Map<String, Object> params) {
        return service.queryStockWarning(text(params, "vegetableName"),
                text(params, "warningType"), params);
    }
}
