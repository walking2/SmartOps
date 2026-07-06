USE smartops_agent;

DROP TABLE IF EXISTS sys_role_permission;
DROP TABLE IF EXISTS sys_user_role;
DROP TABLE IF EXISTS sys_permission;
DROP TABLE IF EXISTS sys_role;
DROP TABLE IF EXISTS sys_user;

CREATE TABLE sys_user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '用户ID',

    username VARCHAR(64) NOT NULL COMMENT '登录账号',
    password_hash VARCHAR(255) NOT NULL COMMENT '密码加密值',
    real_name VARCHAR(64) NOT NULL COMMENT '真实姓名',
    department VARCHAR(64) DEFAULT NULL COMMENT '所属部门：warehouse/finance/purchase/admin',
    status VARCHAR(32) DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/DISABLED',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    UNIQUE KEY uk_username (username),
    INDEX idx_department (department),
    INDEX idx_status (status)
) COMMENT='系统用户表';


CREATE TABLE sys_role (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '角色ID',

    role_code VARCHAR(64) NOT NULL COMMENT '角色编码',
    role_name VARCHAR(64) NOT NULL COMMENT '角色名称',
    description VARCHAR(255) DEFAULT NULL COMMENT '角色说明',
    status VARCHAR(32) DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/DISABLED',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    UNIQUE KEY uk_role_code (role_code),
    INDEX idx_status (status)
) COMMENT='系统角色表';


CREATE TABLE sys_permission (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '权限ID',

    permission_code VARCHAR(128) NOT NULL COMMENT '权限编码',
    permission_name VARCHAR(128) NOT NULL COMMENT '权限名称',
    permission_type VARCHAR(32) NOT NULL COMMENT '权限类型：MENU/API/TOOL/KB/DATA',
    description VARCHAR(255) DEFAULT NULL COMMENT '权限说明',
    status VARCHAR(32) DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/DISABLED',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    UNIQUE KEY uk_permission_code (permission_code),
    INDEX idx_permission_type (permission_type),
    INDEX idx_status (status)
) COMMENT='系统权限表';


CREATE TABLE sys_user_role (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',

    user_id BIGINT NOT NULL COMMENT '用户ID',
    role_id BIGINT NOT NULL COMMENT '角色ID',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',

    UNIQUE KEY uk_user_role (user_id, role_id),
    INDEX idx_user_id (user_id),
    INDEX idx_role_id (role_id)
) COMMENT='用户角色关系表';


CREATE TABLE sys_role_permission (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',

    role_id BIGINT NOT NULL COMMENT '角色ID',
    permission_id BIGINT NOT NULL COMMENT '权限ID',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',

    UNIQUE KEY uk_role_permission (role_id, permission_id),
    INDEX idx_role_id (role_id),
    INDEX idx_permission_id (permission_id)
) COMMENT='角色权限关系表';

INSERT INTO sys_role (role_code, role_name, description) VALUES
('admin', '系统管理员', '拥有系统全部权限'),
('boss', '老板/管理层', '查看全部经营数据和制度文档'),
('warehouse', '仓库人员', '查看库存、损耗、中转站相关数据'),
('finance', '财务人员', '查看财务制度、付款、未付款金额'),
('purchase', '采购人员', '查看采购相关数据');


INSERT INTO sys_permission (permission_code, permission_name, permission_type, description) VALUES
('kb.employee.read', '查看普通员工制度', 'KB', '允许检索普通员工制度文档'),
('kb.warehouse.read', '查看仓库制度', 'KB', '允许检索仓库相关制度文档'),
('kb.finance.read', '查看财务制度', 'KB', '允许检索财务相关制度文档'),
('kb.purchase.read', '查看采购制度', 'KB', '允许检索采购相关制度文档'),

('tool.stock.query', '查询库存', 'TOOL', '允许 Agent 调用库存查询工具'),
('tool.loss.query', '查询损耗', 'TOOL', '允许 Agent 调用损耗查询工具'),
('tool.return.query', '查询退货', 'TOOL', '允许 Agent 调用退货查询工具'),
('tool.purchase.query', '查询采购', 'TOOL', '允许 Agent 调用采购查询工具'),
('tool.transfer.query', '查询中转站记录', 'TOOL', '允许 Agent 调用中转站查询工具'),
('tool.finance.unpaid.query', '查询未付款金额', 'TOOL', '允许 Agent 查询供应商未付款金额'),

('tool.stock.update', '修改库存', 'TOOL', '允许生成库存调整草稿，需人工确认'),
('tool.purchase.create', '创建采购单', 'TOOL', '允许生成采购单草稿，需人工确认'),

('data.business.report.read', '查看经营报表', 'DATA', '允许查看经营分析报表'),
('system.log.read', '查看系统日志', 'API', '允许查看 Agent 工具调用日志');


INSERT INTO sys_role (role_code, role_name, description) VALUES
('admin', '系统管理员', '拥有系统全部权限'),
('boss', '老板/管理层', '查看全部经营数据和制度文档'),
('warehouse', '仓库人员', '查看库存、损耗、中转站相关数据'),
('finance', '财务人员', '查看财务制度、付款、未付款金额'),
('purchase', '采购人员', '查看采购相关数据');


INSERT INTO sys_permission (permission_code, permission_name, permission_type, description) VALUES
('kb.employee.read', '查看普通员工制度', 'KB', '允许检索普通员工制度文档'),
('kb.warehouse.read', '查看仓库制度', 'KB', '允许检索仓库相关制度文档'),
('kb.finance.read', '查看财务制度', 'KB', '允许检索财务相关制度文档'),
('kb.purchase.read', '查看采购制度', 'KB', '允许检索采购相关制度文档'),

('tool.stock.query', '查询库存', 'TOOL', '允许 Agent 调用库存查询工具'),
('tool.loss.query', '查询损耗', 'TOOL', '允许 Agent 调用损耗查询工具'),
('tool.return.query', '查询退货', 'TOOL', '允许 Agent 调用退货查询工具'),
('tool.purchase.query', '查询采购', 'TOOL', '允许 Agent 调用采购查询工具'),
('tool.transfer.query', '查询中转站记录', 'TOOL', '允许 Agent 调用中转站查询工具'),
('tool.finance.unpaid.query', '查询未付款金额', 'TOOL', '允许 Agent 查询供应商未付款金额'),

('tool.stock.update', '修改库存', 'TOOL', '允许生成库存调整草稿，需人工确认'),
('tool.purchase.create', '创建采购单', 'TOOL', '允许生成采购单草稿，需人工确认'),

('data.business.report.read', '查看经营报表', 'DATA', '允许查看经营分析报表'),
('system.log.read', '查看系统日志', 'API', '允许查看 Agent 工具调用日志');


INSERT INTO sys_user (username, password_hash, real_name, department, status) VALUES
('admin', 'demo_password_hash', '系统管理员', 'admin', 'ACTIVE'),
('boss01', 'demo_password_hash', '王总', 'management', 'ACTIVE'),
('warehouse01', 'demo_password_hash', '张仓库', 'warehouse', 'ACTIVE'),
('finance01', 'demo_password_hash', '李财务', 'finance', 'ACTIVE'),
('purchase01', 'demo_password_hash', '赵采购', 'purchase', 'ACTIVE');


INSERT INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
FROM sys_user u
JOIN sys_role r ON u.username = 'admin' AND r.role_code = 'admin';

INSERT INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
FROM sys_user u
JOIN sys_role r ON u.username = 'boss01' AND r.role_code = 'boss';

INSERT INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
FROM sys_user u
JOIN sys_role r ON u.username = 'warehouse01' AND r.role_code = 'warehouse';

INSERT INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
FROM sys_user u
JOIN sys_role r ON u.username = 'finance01' AND r.role_code = 'finance';

INSERT INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
FROM sys_user u
JOIN sys_role r ON u.username = 'purchase01' AND r.role_code = 'purchase';