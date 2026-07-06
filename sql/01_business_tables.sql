USE smartops_agent;

DROP TABLE IF EXISTS purchase_table;

CREATE TABLE purchase_table (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',

    purchase_time DATETIME NOT NULL COMMENT '采购时间',
    purchaser VARCHAR(64) NOT NULL COMMENT '采购人',
    vegetable_type VARCHAR(64) NOT NULL COMMENT '采购蔬菜类型',
    purchase_location VARCHAR(128) DEFAULT NULL COMMENT '采购地点',
    supplier VARCHAR(128) DEFAULT NULL COMMENT '供应商',

    quantity DECIMAL(12,2) DEFAULT 0.00 COMMENT '采购数量',
    unit_price DECIMAL(12,2) DEFAULT 0.00 COMMENT '采购单价',
    purchase_unit VARCHAR(32) DEFAULT NULL COMMENT '采购单位',

    total_amount DECIMAL(12,2) DEFAULT 0.00 COMMENT '采购总金额',
    payable_amount DECIMAL(12,2) DEFAULT 0.00 COMMENT '应付总金额',
    paid_amount DECIMAL(12,2) DEFAULT 0.00 COMMENT '已付总金额',
    unpaid_amount DECIMAL(12,2) DEFAULT 0.00 COMMENT '未付总金额',

    transport_fee DECIMAL(12,2) DEFAULT 0.00 COMMENT '搬运费',
    toll_fee DECIMAL(12,2) DEFAULT 0.00 COMMENT '过路费',
    misc_fee DECIMAL(12,2) DEFAULT 0.00 COMMENT '杂项差旅费',
    misc_fee_note VARCHAR(255) DEFAULT NULL COMMENT '杂项差旅费备注说明',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    INDEX idx_purchase_time (purchase_time),
    INDEX idx_vegetable_type (vegetable_type),
    INDEX idx_supplier (supplier)
) COMMENT='采购表';


DROP TABLE IF EXISTS stock_table;

CREATE TABLE stock_table (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',

    operation_time DATETIME NOT NULL COMMENT '操作时间',
    operation_vegetable_type VARCHAR(64) NOT NULL COMMENT '操作蔬菜类型',
    operation_quantity DECIMAL(12,2) DEFAULT 0.00 COMMENT '操作数量',
    damaged_quantity DECIMAL(12,2) DEFAULT 0.00 COMMENT '损坏数量',
    actual_quantity DECIMAL(12,2) DEFAULT 0.00 COMMENT '实际出/入库数量',
    operation_type VARCHAR(32) NOT NULL COMMENT '操作类型：入库/出库/退货/盘点调整',

    source_type VARCHAR(64) DEFAULT NULL COMMENT '来源类型：采购入库/中转站出库/退货入库/损耗扣减/人工调整',
    source_id BIGINT DEFAULT NULL COMMENT '来源业务ID',
    remark VARCHAR(255) DEFAULT NULL COMMENT '备注',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    INDEX idx_stock_time (operation_time),
    INDEX idx_stock_vegetable (operation_vegetable_type),
    INDEX idx_stock_type (operation_type)
) COMMENT='库存表';


DROP TABLE IF EXISTS transfer_station_table;

CREATE TABLE transfer_station_table (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',

    operation_time DATETIME NOT NULL COMMENT '操作时间',
    operation_type VARCHAR(32) NOT NULL COMMENT '操作类型：入库/出库/退货/损耗',
    operation_vegetable_type VARCHAR(64) NOT NULL COMMENT '操作蔬菜类型',
    operation_quantity DECIMAL(12,2) DEFAULT 0.00 COMMENT '操作数量',
    damaged_quantity DECIMAL(12,2) DEFAULT 0.00 COMMENT '损坏数量',
    actual_quantity DECIMAL(12,2) DEFAULT 0.00 COMMENT '实际出/入库数量',

    sale_price DECIMAL(12,2) DEFAULT 0.00 COMMENT '销售单价',
    receivable_amount DECIMAL(12,2) DEFAULT 0.00 COMMENT '应收金额',
    received_amount DECIMAL(12,2) DEFAULT 0.00 COMMENT '已收金额',
    unreceived_amount DECIMAL(12,2) DEFAULT 0.00 COMMENT '未收金额',

    target_location VARCHAR(128) DEFAULT NULL COMMENT '目标地点：销售点/一号仓/中转站等',
    remark VARCHAR(255) DEFAULT NULL COMMENT '备注',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    INDEX idx_transfer_time (operation_time),
    INDEX idx_transfer_vegetable (operation_vegetable_type),
    INDEX idx_transfer_type (operation_type)
) COMMENT='中转站表';