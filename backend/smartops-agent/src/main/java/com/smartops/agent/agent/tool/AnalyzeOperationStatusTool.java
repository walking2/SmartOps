package com.smartops.agent.agent.tool;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.security.PermissionCodes;
import com.smartops.agent.service.OperationStatusAnalysisService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 多工具联合运营分析工具。
 *
 * <p>工具名称：analyze_operation_status。用户提出“最近运营状况如何 / 给我一份运营分析”等
 * 综合性问题时，大模型只需触发本工具，内部一次性聚合库存预警、损耗、采购、应付款、中转站
 * 五个子域，输出精简的综合报告再由大模型总结，避免大模型多轮规划、串联多个单表查询。</p>
 *
 * <p>各子域权限在编排服务内逐一校验、无权降级；本工具的 permissionCode 仅作顶层调用门槛。</p>
 */
@Component
@RequiredArgsConstructor
public class AnalyzeOperationStatusTool extends AbstractBusinessQueryTool {
    /** 运营综合分析编排服务，承接多子域聚合的实际逻辑。 */
    private final OperationStatusAnalysisService service;

    /** @return 运营综合分析工具名 */
    @Override
    public String getToolName() {
        return "analyze_operation_status";
    }

    /**
     * 声明运营综合分析参数。
     * 暴露给 DeepSeek 的参数契约：startDate、endDate 均为可选 string，缺省分析最近 7 天。
     *
     * @return 运营综合分析工具定义
     */
    @Override
    public AgentToolDefinition getDefinition() {
        return definition(
                "综合分析企业运营状况，一次性汇总库存预警、损耗、采购、供应商应付款、中转站五个方面。"
                        + "适用于“最近运营情况怎么样”“给我一份运营分析”等综合性问题。默认分析最近7天。",
                PermissionCodes.TOOL_OPERATION_ANALYZE,
                param("startDate", "可选，开始日期：今天、昨天、最近7天或 yyyy-MM-dd", false),
                param("endDate", "可选，结束日期 yyyy-MM-dd", false));
    }

    /**
     * @param params 日期参数（startDate/endDate 可选）
     * @return 运营综合分析报告
     */
    @Override
    public Object execute(Map<String, Object> params) {
        return service.analyze(text(params, "startDate"), text(params, "endDate"));
    }
}
