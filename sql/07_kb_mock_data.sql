USE smartops_agent;

-- 示例一：采购入库流程
INSERT INTO kb_document (
    doc_group_id, title, doc_type, department, permission_code,
    security_level, current_version, status, description
) VALUES (
    'KB-PURCHASE-INBOUND', '采购入库操作流程', 'PROCESS', 'purchase',
    'kb.purchase.read', 'NORMAL', 'v1', 'ACTIVE', '采购验收、称重和入库登记流程'
) ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id), current_version = 'v1', status = 'ACTIVE';
SET @purchase_doc_id = LAST_INSERT_ID();

INSERT INTO kb_document_version (
    document_id, doc_group_id, version, title, file_type, status,
    effective_time, parse_status, embedding_status, chunk_count
) VALUES (
    @purchase_doc_id, 'KB-PURCHASE-INBOUND', 'v1', '采购入库操作流程',
    'md', 'ACTIVE', NOW(), 'SUCCESS', 'PENDING', 1
) ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id), status = 'ACTIVE', chunk_count = 1;
SET @purchase_version_id = LAST_INSERT_ID();

INSERT INTO kb_document_chunk (
    document_id, version_id, doc_group_id, chunk_index, chunk_title, chunk_text,
    permission_code, department, security_level, version, status, source_section
) VALUES (
    @purchase_doc_id, @purchase_version_id, 'KB-PURCHASE-INBOUND', 0,
    '采购入库步骤',
    '采购到货后，采购员与仓库员共同核对供应商、菜品名称和采购单。完成称重及质量检查后，登记采购数量、损耗数量和实际入库数量。存在质量异常时应拍照并在备注中说明，确认无误后完成入库。',
    'kb.purchase.read', 'purchase', 'NORMAL', 'v1', 'ACTIVE', '采购入库步骤'
) ON DUPLICATE KEY UPDATE chunk_text = VALUES(chunk_text), status = 'ACTIVE';

-- 示例二：损耗登记规则
INSERT INTO kb_document (
    doc_group_id, title, doc_type, department, permission_code,
    security_level, current_version, status, description
) VALUES (
    'KB-DAMAGE-REGISTER', '菜品损耗登记规范', 'RULE', 'warehouse',
    'kb.warehouse.read', 'NORMAL', 'v1', 'ACTIVE', '仓库和中转站损耗登记规则'
) ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id), current_version = 'v1', status = 'ACTIVE';
SET @damage_doc_id = LAST_INSERT_ID();

INSERT INTO kb_document_version (
    document_id, doc_group_id, version, title, file_type, status,
    effective_time, parse_status, embedding_status, chunk_count
) VALUES (
    @damage_doc_id, 'KB-DAMAGE-REGISTER', 'v1', '菜品损耗登记规范',
    'md', 'ACTIVE', NOW(), 'SUCCESS', 'PENDING', 1
) ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id), status = 'ACTIVE', chunk_count = 1;
SET @damage_version_id = LAST_INSERT_ID();

INSERT INTO kb_document_chunk (
    document_id, version_id, doc_group_id, chunk_index, chunk_title, chunk_text,
    permission_code, department, security_level, version, status, source_section
) VALUES (
    @damage_doc_id, @damage_version_id, 'KB-DAMAGE-REGISTER', 0,
    '损耗登记要求',
    '发现腐烂、破损或分拣损耗时，应按菜品记录损耗数量、发生地点、原因和责任环节。异常损耗应附照片并由负责人复核。同一批次不得在仓库和中转站重复登记损耗。',
    'kb.warehouse.read', 'warehouse', 'NORMAL', 'v1', 'ACTIVE', '损耗登记要求'
) ON DUPLICATE KEY UPDATE chunk_text = VALUES(chunk_text), status = 'ACTIVE';

-- 示例三：供应商结算流程
INSERT INTO kb_document (
    doc_group_id, title, doc_type, department, permission_code,
    security_level, current_version, status, description
) VALUES (
    'KB-SUPPLIER-SETTLEMENT', '供应商结算流程', 'PROCESS', 'finance',
    'kb.finance.read', 'NORMAL', 'v1', 'ACTIVE', '供应商账款核对与付款流程'
) ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id), current_version = 'v1', status = 'ACTIVE';
SET @settlement_doc_id = LAST_INSERT_ID();

INSERT INTO kb_document_version (
    document_id, doc_group_id, version, title, file_type, status,
    effective_time, parse_status, embedding_status, chunk_count
) VALUES (
    @settlement_doc_id, 'KB-SUPPLIER-SETTLEMENT', 'v1', '供应商结算流程',
    'md', 'ACTIVE', NOW(), 'SUCCESS', 'PENDING', 1
) ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id), status = 'ACTIVE', chunk_count = 1;
SET @settlement_version_id = LAST_INSERT_ID();

INSERT INTO kb_document_chunk (
    document_id, version_id, doc_group_id, chunk_index, chunk_title, chunk_text,
    permission_code, department, security_level, version, status, source_section
) VALUES (
    @settlement_doc_id, @settlement_version_id, 'KB-SUPPLIER-SETTLEMENT', 0,
    '结算步骤',
    '财务结算前应核对采购记录、验收入库数量、退货和扣款信息。确认应付金额、已付金额和未付金额后生成结算单，经负责人审批后付款，并及时更新付款状态。',
    'kb.finance.read', 'finance', 'NORMAL', 'v1', 'ACTIVE', '结算步骤'
) ON DUPLICATE KEY UPDATE chunk_text = VALUES(chunk_text), status = 'ACTIVE';
