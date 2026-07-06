package com.smartops.agent.agent.tool;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.agent.AgentToolExecutor;
import com.smartops.agent.agent.AgentToolParam;
import com.smartops.agent.security.PermissionCodes;
import com.smartops.agent.service.StockService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 查询当前库存工具。
 *
 * 工具名称：
 * query_current_stock
 *
 * 作用：
 * 1. 根据菜品名称查询当前库存。
 * 2. 支持菜品别名标准化，例如西红柿 -> 番茄。
 * 3. 菜品名称有歧义时返回候选项，暂停本次调用等待用户确认。
 *
 * 示例用户问题：
 * 1. 白菜还有多少库存？
 * 2. 查一下西红柿的库存。
 */
@Component
public class QueryCurrentStockTool implements AgentToolExecutor {

    /** 库存查询业务服务。 */
    private final StockService stockService;

    /**
     * 构造函数注入库存服务。
     *
     * @param stockService 库存查询业务服务
     */
    public QueryCurrentStockTool(StockService stockService) {
        this.stockService = stockService;
    }

    /**
     * 返回工具名称。
     *
     * @return 工具名称
     */
    @Override
    public String getToolName() {
        return "query_current_stock";
    }

    /**
     * 返回工具定义。
     *
     * 暴露给 DeepSeek 的参数契约：
     * vegetableName（string，必填）——用户想查询的菜品名称，可以是标准名或别名。
     *
     * @return 工具定义
     */
    @Override
    public AgentToolDefinition getDefinition() {
        AgentToolDefinition tool = new AgentToolDefinition();
        tool.setToolName(getToolName());
        tool.setDescription("根据菜品名称查询当前库存，支持菜品别名标准化。如果菜品名称有歧义，需要返回候选项让用户确认。");
        tool.setToolType("QUERY");
        tool.setPermissionCode(PermissionCodes.TOOL_STOCK_QUERY);
        tool.setDangerous(false);

        AgentToolParam vegetableNameParam = new AgentToolParam();
        vegetableNameParam.setName("vegetableName");
        vegetableNameParam.setType("string");
        vegetableNameParam.setRequired(true);
        vegetableNameParam.setDescription("用户想查询的菜品名称，例如：白菜、西红柿、青菜");

        tool.setParams(List.of(vegetableNameParam));
        return tool;
    }

    /**
     * 执行当前库存查询。
     *
     * 先校验必填参数 vegetableName，再委托 StockService 完成别名标准化和库存查询。
     *
     * @param params DeepSeek 提取出来的工具参数
     * @return 库存查询结果，或菜品名称歧义时的候选澄清结果
     */
    @Override
    public Object execute(Map<String, Object> params) {
        if (params == null || params.get("vegetableName") == null) {
            throw new IllegalArgumentException("vegetableName 参数不能为空");
        }

        String vegetableName = String.valueOf(params.get("vegetableName"));
        // 透传工具名和原始 params，便于名称歧义时挂起本次调用、等待用户澄清后恢复
        return stockService.queryCurrentStockWithNormalize(vegetableName,getToolName(),params);
    }
}
