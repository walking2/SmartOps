USE smartops_agent;

CREATE TABLE IF NOT EXISTS stock_warning_rule (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '规则ID',
    vegetable_name VARCHAR(64) NOT NULL COMMENT '标准菜品名称',
    min_quantity DECIMAL(12,2) NOT NULL DEFAULT 0 COMMENT '最低安全库存',
    max_quantity DECIMAL(12,2) NOT NULL COMMENT '最高合理库存',
    target_quantity DECIMAL(12,2) NOT NULL COMMENT '建议补货目标库存',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/DISABLED',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_warning_vegetable (vegetable_name),
    INDEX idx_warning_status (status)
) COMMENT='库存预警规则表';

-- 默认阈值仅用于演示，生产环境应由业务人员按周转能力维护。
INSERT INTO stock_warning_rule
    (vegetable_name, min_quantity, max_quantity, target_quantity, status)
VALUES
    ('白菜', 200, 1000, 500, 'ACTIVE'),
    ('土豆', 300, 1500, 800, 'ACTIVE'),
    ('番茄', 150, 800, 400, 'ACTIVE'),
    ('小白菜', 100, 500, 250, 'ACTIVE'),
    ('上海青', 100, 500, 250, 'ACTIVE'),
    ('黄瓜', 120, 600, 300, 'ACTIVE'),
    ('香菇', 50, 300, 150, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    min_quantity = VALUES(min_quantity),
    max_quantity = VALUES(max_quantity),
    target_quantity = VALUES(target_quantity),
    status = VALUES(status);
