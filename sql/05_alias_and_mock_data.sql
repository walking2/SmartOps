USE smartops_agent;

DROP TABLE IF EXISTS vegetable_alias;

CREATE TABLE vegetable_alias (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',

    standard_name VARCHAR(64) NOT NULL COMMENT '标准菜品名称',
    alias_name VARCHAR(64) NOT NULL COMMENT '别名/用户常用叫法',
    category VARCHAR(64) DEFAULT NULL COMMENT '菜品分类：叶菜类/根茎类/瓜果类/菌菇类等',
    default_unit VARCHAR(32) DEFAULT 'kg' COMMENT '默认单位',
    is_primary TINYINT DEFAULT 0 COMMENT '是否主名称：0否，1是',
    status VARCHAR(32) DEFAULT 'ACTIVE' COMMENT '状态：ACTIVE/DISABLED',
    remark VARCHAR(255) DEFAULT NULL COMMENT '备注',

    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    UNIQUE KEY uk_standard_alias (standard_name, alias_name),
    INDEX idx_alias_name (alias_name),
    INDEX idx_standard_name (standard_name),
    INDEX idx_category (category),
    INDEX idx_status (status)
) COMMENT='菜品别名表';


INSERT INTO vegetable_alias
(standard_name, alias_name, category, default_unit, is_primary, remark)
VALUES
('白菜', '白菜', '叶菜类', 'kg', 1, '标准名称'),
('白菜', '大白菜', '叶菜类', 'kg', 0, '常用别名'),
('白菜', '包心白菜', '叶菜类', 'kg', 0, '常用别名'),

('小白菜', '小白菜', '叶菜类', 'kg', 1, '标准名称'),
('小白菜', '青菜', '叶菜类', 'kg', 0, '青菜可能指多种菜，需要追问'),

('上海青', '上海青', '叶菜类', 'kg', 1, '标准名称'),
('上海青', '青菜', '叶菜类', 'kg', 0, '青菜可能指多种菜，需要追问'),

('油麦菜', '油麦菜', '叶菜类', 'kg', 1, '标准名称'),
('油麦菜', '青菜', '叶菜类', 'kg', 0, '青菜可能指多种菜，需要追问'),

('生菜', '生菜', '叶菜类', 'kg', 1, '标准名称'),
('生菜', '青菜', '叶菜类', 'kg', 0, '青菜可能指多种菜，需要追问'),

('土豆', '土豆', '根茎类', 'kg', 1, '标准名称'),
('土豆', '马铃薯', '根茎类', 'kg', 0, '常用别名'),

('番茄', '番茄', '瓜果类', 'kg', 1, '标准名称'),
('番茄', '西红柿', '瓜果类', 'kg', 0, '常用别名'),

('黄瓜', '黄瓜', '瓜果类', 'kg', 1, '标准名称'),
('香菇', '香菇', '菌菇类', 'kg', 1, '标准名称');



INSERT INTO purchase_table (
    purchase_time, purchaser, vegetable_type, purchase_location, supplier,
    quantity, unit_price, purchase_unit,
    total_amount, payable_amount, paid_amount, unpaid_amount,
    transport_fee, toll_fee, misc_fee, misc_fee_note
) VALUES
(DATE_ADD(CURDATE(), INTERVAL 7 HOUR), '赵采购', '白菜', '城北批发市场', '绿源蔬菜供应商', 500.00, 1.8000, 'kg', 900.00, 900.00, 500.00, 400.00, 50.00, 20.00, 10.00, '今日早班采购'),
(DATE_ADD(CURDATE(), INTERVAL 8 HOUR), '赵采购', '土豆', '城北批发市场', '绿源蔬菜供应商', 800.00, 2.2000, 'kg', 1760.00, 1760.00, 1760.00, 0.00, 80.00, 30.00, 0.00, '今日采购'),
(DATE_ADD(CURDATE(), INTERVAL 9 HOUR), '赵采购', '番茄', '南郊农贸市场', '鲜达农业有限公司', 300.00, 3.5000, 'kg', 1050.00, 1050.00, 600.00, 450.00, 40.00, 15.00, 5.00, '部分未付款'),

(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 1 DAY), INTERVAL 7 HOUR), '赵采购', '白菜', '城北批发市场', '绿源蔬菜供应商', 450.00, 1.7000, 'kg', 765.00, 765.00, 765.00, 0.00, 45.00, 20.00, 0.00, '昨日采购'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 2 DAY), INTERVAL 7 HOUR), '赵采购', '小白菜', '城北批发市场', '本地叶菜合作社', 260.00, 2.6000, 'kg', 676.00, 676.00, 300.00, 376.00, 35.00, 10.00, 0.00, '叶菜采购'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 3 DAY), INTERVAL 7 HOUR), '赵采购', '上海青', '城北批发市场', '本地叶菜合作社', 240.00, 2.8000, 'kg', 672.00, 672.00, 672.00, 0.00, 35.00, 10.00, 0.00, '叶菜采购'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 4 DAY), INTERVAL 8 HOUR), '赵采购', '黄瓜', '南郊农贸市场', '鲜达农业有限公司', 350.00, 2.4000, 'kg', 840.00, 840.00, 500.00, 340.00, 40.00, 20.00, 5.00, '瓜果采购'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 5 DAY), INTERVAL 7 HOUR), '赵采购', '香菇', '西郊菌菇基地', '菌香供应链', 120.00, 8.5000, 'kg', 1020.00, 1020.00, 1020.00, 0.00, 30.00, 10.00, 0.00, '菌菇采购');


INSERT INTO stock_table (
    operation_time, operation_vegetable_type, operation_quantity,
    damaged_quantity, actual_quantity, operation_type,
    source_type, source_id, remark
) VALUES
(DATE_ADD(CURDATE(), INTERVAL 8 HOUR), '白菜', 500.00, 12.00, 488.00, '入库', '采购入库', 1, '采购入库，初检损耗12kg'),
(DATE_ADD(CURDATE(), INTERVAL 10 HOUR), '白菜', 180.00, 0.00, 180.00, '出库', '中转站出库', NULL, '发往中转站'),
(DATE_ADD(CURDATE(), INTERVAL 11 HOUR), '白菜', 0.00, 8.00, 8.00, '损耗', '损耗扣减', NULL, '仓库复检发现损耗'),

(DATE_ADD(CURDATE(), INTERVAL 8 HOUR), '土豆', 800.00, 5.00, 795.00, '入库', '采购入库', 2, '采购入库'),
(DATE_ADD(CURDATE(), INTERVAL 10 HOUR), '土豆', 300.00, 0.00, 300.00, '出库', '中转站出库', NULL, '发往中转站'),

(DATE_ADD(CURDATE(), INTERVAL 9 HOUR), '番茄', 300.00, 18.00, 282.00, '入库', '采购入库', 3, '番茄破损较多'),
(DATE_ADD(CURDATE(), INTERVAL 12 HOUR), '番茄', 0.00, 10.00, 10.00, '损耗', '损耗扣减', NULL, '二次分拣损耗'),

(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 1 DAY), INTERVAL 8 HOUR), '白菜', 450.00, 10.00, 440.00, '入库', '采购入库', 4, '昨日入库'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 1 DAY), INTERVAL 10 HOUR), '白菜', 200.00, 0.00, 200.00, '出库', '中转站出库', NULL, '昨日发往中转站'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 1 DAY), INTERVAL 13 HOUR), '白菜', 0.00, 6.00, 6.00, '损耗', '损耗扣减', NULL, '昨日仓库损耗'),

(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 2 DAY), INTERVAL 8 HOUR), '小白菜', 260.00, 20.00, 240.00, '入库', '采购入库', 5, '小白菜损耗偏高'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 2 DAY), INTERVAL 11 HOUR), '小白菜', 120.00, 0.00, 120.00, '出库', '中转站出库', NULL, '发往中转站'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 2 DAY), INTERVAL 14 HOUR), '小白菜', 0.00, 15.00, 15.00, '损耗', '损耗扣减', NULL, '叶菜损耗偏高'),

(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 3 DAY), INTERVAL 8 HOUR), '上海青', 240.00, 8.00, 232.00, '入库', '采购入库', 6, '上海青入库'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 3 DAY), INTERVAL 11 HOUR), '上海青', 100.00, 0.00, 100.00, '出库', '中转站出库', NULL, '发往中转站'),

(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 4 DAY), INTERVAL 8 HOUR), '黄瓜', 350.00, 6.00, 344.00, '入库', '采购入库', 7, '黄瓜入库'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 4 DAY), INTERVAL 11 HOUR), '黄瓜', 150.00, 0.00, 150.00, '出库', '中转站出库', NULL, '发往中转站'),

(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 5 DAY), INTERVAL 8 HOUR), '香菇', 120.00, 2.00, 118.00, '入库', '采购入库', 8, '香菇入库'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 5 DAY), INTERVAL 11 HOUR), '香菇', 50.00, 0.00, 50.00, '出库', '中转站出库', NULL, '发往中转站');


INSERT INTO transfer_station_table (
    operation_time, operation_type, operation_vegetable_type,
    operation_quantity, damaged_quantity, actual_quantity,
    sale_price, receivable_amount, received_amount, unreceived_amount,
    target_location, remark
) VALUES
(DATE_ADD(CURDATE(), INTERVAL 11 HOUR), '入库', '白菜', 180.00, 5.00, 175.00, 0.00, 0.00, 0.00, 0.00, '中转站', '中转站入库，二次分拣损耗5kg'),
(DATE_ADD(CURDATE(), INTERVAL 13 HOUR), '出库', '白菜', 120.00, 0.00, 120.00, 2.6000, 312.00, 200.00, 112.00, '销售点A', '发往销售点A'),
(DATE_ADD(CURDATE(), INTERVAL 15 HOUR), '退货', '白菜', 20.00, 2.00, 18.00, 0.00, 0.00, 0.00, 0.00, '一号仓', '销售点退回，部分叶片损坏'),

(DATE_ADD(CURDATE(), INTERVAL 11 HOUR), '入库', '土豆', 300.00, 2.00, 298.00, 0.00, 0.00, 0.00, 0.00, '中转站', '土豆入库'),
(DATE_ADD(CURDATE(), INTERVAL 14 HOUR), '出库', '土豆', 220.00, 0.00, 220.00, 3.1000, 682.00, 682.00, 0.00, '销售点B', '发往销售点B'),

(DATE_ADD(CURDATE(), INTERVAL 12 HOUR), '入库', '番茄', 150.00, 8.00, 142.00, 0.00, 0.00, 0.00, 0.00, '中转站', '番茄二次损耗较高'),
(DATE_ADD(CURDATE(), INTERVAL 15 HOUR), '出库', '番茄', 100.00, 0.00, 100.00, 4.8000, 480.00, 300.00, 180.00, '销售点A', '发往销售点A'),

(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 1 DAY), INTERVAL 11 HOUR), '入库', '白菜', 200.00, 4.00, 196.00, 0.00, 0.00, 0.00, 0.00, '中转站', '昨日中转站入库'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 1 DAY), INTERVAL 14 HOUR), '出库', '白菜', 150.00, 0.00, 150.00, 2.5000, 375.00, 375.00, 0.00, '销售点B', '昨日销售点出库'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 1 DAY), INTERVAL 16 HOUR), '退货', '白菜', 15.00, 1.00, 14.00, 0.00, 0.00, 0.00, 0.00, '一号仓', '昨日销售点退货'),

(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 2 DAY), INTERVAL 11 HOUR), '入库', '小白菜', 120.00, 12.00, 108.00, 0.00, 0.00, 0.00, 0.00, '中转站', '小白菜中转损耗偏高'),
(DATE_ADD(DATE_SUB(CURDATE(), INTERVAL 2 DAY), INTERVAL 14 HOUR), '出库', '小白菜', 80.00, 0.00, 80.00, 3.6000, 288.00, 100.00, 188.00, '销售点A', '部分未收款');