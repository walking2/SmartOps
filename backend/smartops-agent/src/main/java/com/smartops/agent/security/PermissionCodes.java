package com.smartops.agent.security;

/**
 * RBAC 权限码常量表。
 *
 * 集中定义系统角色码、Agent 工具权限码，以及供 @PreAuthorize 使用的 SpEL 表达式，
 * 权限码需与数据库权限表中的编码保持一致。
 */
public final class PermissionCodes {
    /** 管理员角色码，控制知识库索引管理等管理员专属接口 */
    public static final String ROLE_ADMIN = "admin";

    /** 库存查询权限，控制 QueryCurrentStockTool、QueryStockWarningTool 及库存查询接口 */
    public static final String TOOL_STOCK_QUERY = "tool.stock.query";
    /** 采购查询权限，控制 QueryPurchaseSummaryTool（采购汇总查询工具） */
    public static final String TOOL_PURCHASE_QUERY = "tool.purchase.query";
    /** 损耗查询权限，控制 AnalyzeDamageLossTool（损耗分析工具） */
    public static final String TOOL_LOSS_QUERY = "tool.loss.query";
    /** 中转站库存查询权限，控制 QueryTransferStationStockTool */
    public static final String TOOL_TRANSFER_QUERY = "tool.transfer.query";
    /** 财务未付款查询权限，控制 QuerySupplierPayableTool（供应商应付款查询工具） */
    public static final String TOOL_FINANCE_UNPAID_QUERY = "tool.finance.unpaid.query";
    /** 员工知识库读取权限，控制 QueryKnowledgeBaseTool（知识库检索工具） */
    public static final String KB_EMPLOYEE_READ = "kb.employee.read";
    /** 运营综合分析权限，控制 AnalyzeOperationStatusTool（多工具联合运营分析工具的调用门槛） */
    public static final String TOOL_OPERATION_ANALYZE = "tool.operation.analyze";

    /** @PreAuthorize 表达式：要求持有库存查询权限 */
    public static final String HAS_STOCK_QUERY = "hasAuthority('" + TOOL_STOCK_QUERY + "')";
    /** @PreAuthorize 表达式：要求持有管理员角色 */
    public static final String HAS_ADMIN_ROLE = "hasRole('" + ROLE_ADMIN + "')";

    /** 常量类禁止实例化 */
    private PermissionCodes() {
    }
}
