package com.smartops.agent.agent.tool;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.security.PermissionCodes;
import com.smartops.agent.service.BusinessOperationQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/** 分析仓库和中转站损耗量及损耗率。 */
@Component
@RequiredArgsConstructor
public class AnalyzeDamageLossTool extends AbstractBusinessQueryTool {
    /** 业务运营查询服务，承接损耗分析的实际查询逻辑。 */
    private final BusinessOperationQueryService service;

    /** @return 损耗分析工具名 */
    @Override
    public String getToolName() {
        return "analyze_damage_loss";
    }

    /**
     * 声明损耗量、损耗率和异常损耗分析场景。
     * 暴露给 DeepSeek 的参数契约：startDate、endDate、vegetableName 均为可选 string。
     *
     * @return 损耗分析工具定义
     */
    @Override
    public AgentToolDefinition getDefinition() {
        return definition(
                "分析采购入库、仓库和中转站的菜品损耗量、总损耗及损耗率，支持查找损耗最多或损耗率异常的菜品。默认查询今天。",
                PermissionCodes.TOOL_LOSS_QUERY,
                param("startDate", "可选，开始日期：今天、昨天、最近7天或 yyyy-MM-dd", false),
                param("endDate", "可选，结束日期 yyyy-MM-dd", false),
                param("vegetableName", "可选，菜品标准名或别名", false));
    }

    /**
     * @param params 日期、菜品及内部会话参数
     * @return 损耗分析或菜品澄清结果
     */
    @Override
    public Object execute(Map<String, Object> params) {
        return service.analyzeDamageLoss(text(params, "startDate"), text(params, "endDate"),
                text(params, "vegetableName"), params);
    }
}
