package com.smartops.agent.agent.tool;


import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.agent.AgentToolExecutor;
import com.smartops.agent.agent.AgentToolParam;
import com.smartops.agent.dto.StockQueryResultDTO;
import com.smartops.agent.dto.VegetableNormalizeResultDTO;
import com.smartops.agent.purchase.dto.PurchaseSummaryResult;
import com.smartops.agent.security.PermissionCodes;
import com.smartops.agent.service.PurchaseSummaryService;
import com.smartops.agent.service.VegetableAliasService;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * 查询采购汇总工具。
 *
 * 工具名称：
 * query_purchase_summary
 *
 * 作用：
 * 1. 支持查询今天、昨天、最近 7 天等采购汇总。
 * 2. 支持按菜品名称查询采购汇总。
 * 3. 支持菜品别名标准化，例如西红柿 -> 番茄。
 *
 * 示例用户问题：
 * 1. 今天采购了哪些菜？
 * 2. 今天采购总金额是多少？
 * 3. 昨天西红柿采购了多少？
 * 4. 最近 7 天番茄采购金额是多少？
 */
@Component
@RequiredArgsConstructor
public class QueryPurchaseSummaryTool implements AgentToolExecutor {

    /**
     * 工具名称。
     *
     * DeepSeek Function Call 会根据这个名称调用工具。
     */
    private static final String TOOL_NAME = "query_purchase_summary";

    /**
     * 采购汇总业务服务。
     */
    private final PurchaseSummaryService purchaseSummaryService;

    /**
     * 菜品别名标准化服务。
     *
     * 作用：
     * 用户说“西红柿”，系统可以转换为标准菜品名“番茄”。
     */
    /**
     * 返回工具名称。
     *
     * @return 工具名称
     */
    @Override
    public String getToolName() {
        return TOOL_NAME;
    }

    /**
     * 返回工具定义。
     *
     * 这个定义会传给 DeepSeek，
     * DeepSeek 会根据 description 和 params 判断什么时候调用这个工具。
     *
     * @return 工具定义
     */
    @Override
    public AgentToolDefinition getDefinition() {
        AgentToolDefinition definition = new AgentToolDefinition();
        definition.setToolName(getToolName());
        definition.setToolType("QUERY");
        definition.setPermissionCode(PermissionCodes.TOOL_PURCHASE_QUERY);
        definition.setDangerous(false);
        definition.setDescription("""
                查询采购汇总数据。
                适用于用户询问采购情况、采购金额、采购数量、某个菜品采购了多少、今天采购了哪些菜、昨天采购汇总、最近7天采购情况等场景。
                如果用户提到菜品名称，请提取为 vegetableName。
                如果用户提到今天、昨天、最近7天、具体日期，请提取为 startDate 和 endDate。
                """);

        AgentToolParam startDateParam = new AgentToolParam();
        startDateParam.setName("startDate");
        startDateParam.setType("string");
        startDateParam.setRequired(false);
        startDateParam.setDescription("""
                查询开始日期。
                可以传 yyyy-MM-dd，例如 2026-07-02。
                也可以传中文日期表达，例如：今天、昨天、最近7天、近7天。
                如果用户没有指定时间，可以不传，系统默认查询今天。
                """);

        AgentToolParam endDateParam = new AgentToolParam();
        endDateParam.setName("endDate");
        endDateParam.setType("string");
        endDateParam.setRequired(false);
        endDateParam.setDescription("""
                查询结束日期。
                可以传 yyyy-MM-dd，例如 2026-07-02。
                如果用户只说今天、昨天、最近7天，可以不传 endDate。
                """);

        AgentToolParam vegetableNameParam = new AgentToolParam();
        vegetableNameParam.setName("vegetableName");
        vegetableNameParam.setType("string");
        vegetableNameParam.setRequired(false);
        vegetableNameParam.setDescription("""
                用户想查询的菜品名称。
                可以是标准名称，也可以是别名。
                例如：西红柿、番茄、土豆、马铃薯、青椒。
                如果用户没有指定具体菜品，可以不传。
                """);

        definition.setParams(List.of(startDateParam, endDateParam, vegetableNameParam));

        return definition;
    }

    /**
     * 执行采购汇总查询工具。
     *
     * @param params DeepSeek 提取出来的工具参数
     * @return 采购汇总结果
     */
    @Override
    public Object execute(Map<String, Object> params) {
        String startDate = getStringParam(params, "startDate");
        String endDate = getStringParam(params, "endDate");
        String vegetableName = getStringParam(params, "vegetableName");
        // _conversationId 是后端注入的内部会话参数（非 DeepSeek 提取），用于菜品歧义时挂起并恢复本次调用
        String conversationId = getStringParam(params, "_conversationId");



        return purchaseSummaryService.querySummary(
                startDate,
                endDate,
                vegetableName,
                conversationId,
                params);
    }

    /**
     * 从工具参数 Map 中安全获取字符串参数。
     *
     * @param params 参数 Map
     * @param paramName 参数名称
     * @return 字符串参数
     */
    private String getStringParam(Map<String, Object> params, String paramName) {
        if (params == null || params.isEmpty()) {
            return null;
        }

        Object value = params.get(paramName);

        if (value == null) {
            return null;
        }

        String stringValue = value.toString();

        if (stringValue.isBlank()) {
            return null;
        }

        return stringValue.trim();
    }
}
