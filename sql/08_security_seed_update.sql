USE smartops_agent;

-- Demo-only initial password: SmartOps@123. Change it immediately after first login.
UPDATE sys_user
SET password_hash = '{bcrypt}$2a$10$ioqeYiGz5pI/oMVL07ACHeqckoQevuuiSUOlD5bEobmgw/OvRLm92'
WHERE password_hash = 'demo_password_hash';

-- Populate role permissions idempotently for the existing RBAC seed data.
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p
WHERE r.role_code = 'admin';

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.permission_code IN (
    'kb.employee.read', 'kb.warehouse.read', 'kb.finance.read', 'kb.purchase.read',
    'tool.stock.query', 'tool.loss.query', 'tool.return.query',
    'tool.purchase.query', 'tool.transfer.query', 'tool.finance.unpaid.query',
    'data.business.report.read'
)
WHERE r.role_code = 'boss';

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.permission_code IN (
    'kb.employee.read', 'kb.warehouse.read', 'tool.stock.query',
    'tool.loss.query', 'tool.return.query', 'tool.transfer.query'
)
WHERE r.role_code = 'warehouse';

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.permission_code IN (
    'kb.employee.read', 'kb.finance.read', 'tool.finance.unpaid.query'
)
WHERE r.role_code = 'finance';

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.permission_code IN (
    'kb.employee.read', 'kb.purchase.read', 'tool.purchase.query'
)
WHERE r.role_code = 'purchase';
