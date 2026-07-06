package com.smartops.agent.agent.tool;

import com.smartops.agent.agent.AgentToolDefinition;
import com.smartops.agent.security.PermissionCodes;
import com.smartops.agent.service.KnowledgeSearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/** 回答企业制度、流程、规则和操作手册问题的知识库工具。 */
@Component
@RequiredArgsConstructor
public class QueryKnowledgeBaseTool extends AbstractBusinessQueryTool {
    /** 知识库检索服务，承接制度文档的实际检索逻辑。 */
    private final KnowledgeSearchService service;

    /**
     * @return 提供给模型识别的稳定 snake_case 工具名
     */
    @Override
    public String getToolName() {
        return "query_knowledge_base";
    }

    /**
     * 声明知识库工具的使用场景和参数约束。
     * 描述中特别限制模型只能依据检索内容作答，降低制度问答幻觉。
     *
     * @return DeepSeek Function Call 工具定义
     */
    @Override
    public AgentToolDefinition getDefinition() {
        return definition(
                """
                检索企业知识库，用于回答采购流程、入库规范、损耗登记、供应商结算、
                库存异常处理、财务制度和内部操作手册等制度性问题。
                keyword 应提取为简短核心业务词，不要传完整问句。
                最终回答只能依据检索结果，不得编造未检索到的制度内容。
                """,
                PermissionCodes.KB_EMPLOYEE_READ,
                param("keyword", "必填，核心检索词，例如：采购入库、损耗登记、供应商结算", true),
                param("docType", "可选：POLICY/PROCESS/RULE/MANUAL/REPORT", false),
                param("department", "可选：warehouse/finance/purchase/admin/common", false),
                param("limit", "number", "可选，返回分块数，默认5，最大10", false));
    }

    /**
     * 执行基础知识库检索。
     *
     * @param params 模型提取的 keyword、docType、department 和 limit
     * @return 结构化知识检索结果
     */
    @Override
    public Object execute(Map<String, Object> params) {
        return service.search(text(params, "keyword"), text(params, "docType"),
                text(params, "department"), integer(params, "limit"));
    }
}
