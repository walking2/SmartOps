USE smartops_agent;

-- 运营综合分析工具（analyze_operation_status）的调用权限。
-- 该工具聚合库存/采购/损耗/应付款/中转站多个子域，属于管理层视角的综合分析能力，
-- 因此授予 admin（全权）与 boss（管理层，查看全部经营数据）。
-- 各子域的明细仍受子权限（tool.stock.query 等）单独控制：聚合工具内部逐一校验，
-- 无对应子权限的用户会跳过该子域，故这里只需授予顶层调用门槛权限。

-- 1. 注册权限（幂等）
INSERT IGNORE INTO sys_permission (permission_code, permission_name, permission_type, description) VALUES
('tool.operation.analyze', '运营综合分析', 'TOOL', '允许 Agent 调用多工具联合运营分析工具');

-- 2. 授予 admin（重跑全权交叉授权，仅新权限会实际写入，INSERT IGNORE 保证幂等）
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.permission_code = 'tool.operation.analyze'
WHERE r.role_code = 'admin';

-- 3. 授予 boss（管理层查看全部经营数据）
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.permission_code = 'tool.operation.analyze'
WHERE r.role_code = 'boss';
